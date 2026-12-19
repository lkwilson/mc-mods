package lkwilson.mono.nextbook

import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.context.CommandContext
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.commands.arguments.ResourceArgument
import net.minecraft.core.BlockPos
import net.minecraft.core.Holder
import net.minecraft.core.registries.Registries
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent
import net.minecraft.resources.Identifier
import net.minecraft.server.permissions.PermissionLevel
import net.minecraft.tags.EnchantmentTags
import net.minecraft.world.entity.npc.villager.Villager
import net.minecraft.world.entity.npc.villager.VillagerType
import net.minecraft.world.item.enchantment.Enchantment
import net.minecraft.world.item.trading.MerchantOffers
import net.minecraft.world.phys.AABB

/**
 * - `/nextbook`: the next max level book that nobody nearby sells, or not as cheaply
 * - `/nextbook all`: every max level book that nobody nearby sells, and when the last one comes
 * - `/nextbook all better`: the same, with the ones that nobody nearby sells as cheaply
 * - `/nextbook <enchantment> better`: the same, for one enchantment
 * - `/nextbook <enchantment>`: the next such book, at any level and cost
 * - `/nextbook skip ...`: uses up the rerolls before that book, so that the next librarian sells it.
 *   With `all`, it's the next max level book that nobody nearby sells, at any cost.
 */
object NextBookCommand {
  /** Far more than it takes to see every book, so one not found by then probably isn't sold. */
  const val MAX_REROLLS = 1000

  /** The same for seeing all of them at max level, where the last one can take over 1000. */
  const val MAX_REROLLS_ALL = 10_000

  /** How far to look for villagers that already sell a book, enough for a trading hall. */
  const val OWNED_RANGE = 64.0

  private const val VILLAGER_RANGE = 16.0
  private val PERMISSION = Identifier.fromNamespaceAndPath("nextbook", "command")

  fun create(): LiteralArgumentBuilder<CommandSourceStack> =
          Commands.literal("nextbook")
                  .requires(PermissionPredicates.require(PERMISSION, PermissionLevel.GAMEMASTERS))
                  .then(
                          Commands.literal("all")
                                  .executes { findAll(it.source, better = false) }
                                  .then(
                                          Commands.literal("better").executes {
                                            findAll(it.source, better = true)
                                          }
                                  )
                  )
                  .searches(skip = false)
                  .then(
                          Commands.literal("skip")
                                  .then(
                                          Commands.literal("all")
                                                  .executes { findMissing(it.source, skip = true) }
                                                  .then(
                                                          // The first of all the better ones
                                                          Commands.literal("better").executes {
                                                            findBetter(it.source, null, skip = true)
                                                          }
                                                  )
                                  )
                                  .searches(skip = true)
                  )

  /** Adds the searches for a single book, which go on to [skip] to it or only tell about it. */
  private fun LiteralArgumentBuilder<CommandSourceStack>.searches(skip: Boolean) =
          executes { findBetter(it.source, null, skip) }
                  .then(
                          Commands.argument(
                                          "enchantment",
                                          ResourceArgument.resource(Registries.ENCHANTMENT)
                                  )
                                  .executes { findAny(it.source, enchantment(it), skip) }
                                  .then(
                                          Commands.literal("better").executes {
                                            findBetter(it.source, enchantment(it), skip)
                                          }
                                  )
                  )

  private fun enchantment(context: CommandContext<CommandSourceStack>): Holder<Enchantment> =
          ResourceArgument.getEnchantment(context, "enchantment")

  private fun findAny(
          source: CommandSourceStack,
          enchantment: Holder<Enchantment>,
          skip: Boolean
  ): Int =
          find(
                  source,
                  skip,
                  Component.literal("No ").append(enchantment.value().description()),
                  { it.enchantment == enchantment },
                  { Component.empty() }
          )

  /** Looks at every enchantment except curses if [enchantment] is null. */
  private fun findBetter(
          source: CommandSourceStack,
          enchantment: Holder<Enchantment>?,
          skip: Boolean
  ): Int {
    val owned = Books.nearby(source.level, source.position, OWNED_RANGE)
    val name = enchantment?.value()?.description() ?: Component.literal("book")
    return find(
            source,
            skip,
            Component.literal("No better ").append(name),
            { book ->
              val wanted =
                      if (enchantment == null) !book.enchantment.`is`(EnchantmentTags.CURSE)
                      else book.enchantment == enchantment
              val current = owned[book.enchantment]
              wanted && book.isMaxLevel && (current == null || book.cost < current.book.cost)
            },
            { comparison(it, owned) }
    )
  }

  private fun comparison(book: Book, owned: Map<Holder<Enchantment>, OwnedBook>): Component {
    val current = owned[book.enchantment]
    return Component.literal(
            if (current == null) " (nobody nearby sells it)"
            else " (replaces the one @ ${current.book.cost} at ${current.pos.toShortString()})"
    )
  }

  /** The first book that [findAll] would list. */
  private fun findMissing(source: CommandSourceStack, skip: Boolean): Int {
    val owned = Books.nearby(source.level, source.position, OWNED_RANGE)
    return find(
            source,
            skip,
            Component.literal("No missing book"),
            {
              it.isMaxLevel &&
                      !it.enchantment.`is`(EnchantmentTags.CURSE) &&
                      it.enchantment !in owned
            },
            { comparison(it, owned) }
    )
  }

  /**
   * Lists the first max level book of every enchantment that nobody nearby sells at that level,
   * except curses. With [better], also the first cheaper one of those that are sold nearby, and what
   * each one replaces. The command's result is the number of rerolls until the last one, or 0 if
   * nothing is missing or some never come.
   */
  private fun findAll(source: CommandSourceStack, better: Boolean): Int {
    val owned = Books.nearby(source.level, source.position, OWNED_RANGE)
    val missing =
            source.level
                    .registryAccess()
                    .lookupOrThrow(Registries.ENCHANTMENT)
                    .listElements()
                    .filter { it.`is`(EnchantmentTags.TRADEABLE) && !it.`is`(EnchantmentTags.CURSE) }
                    .filter { better || it !in owned }
                    .toList()
                    .toMutableSet<Holder<Enchantment>>()
    if (missing.isEmpty()) {
      source.sendSuccess(
              { Component.literal("Villagers nearby sell every book at its max level") },
              false
      )
      return 0
    }
    val librarians = librarians(source) ?: return 0

    val found = mutableListOf<Pair<Int, Book>>()
    for ((index, offers) in librarians.take(MAX_REROLLS_ALL).withIndex()) {
      for (book in Books.of(offers)) {
        val current = owned[book.enchantment]
        if (book.isMaxLevel &&
                        (current == null || book.cost < current.book.cost) &&
                        missing.remove(book.enchantment)
        ) {
          found += index + 1 to book
        }
      }
      if (missing.isEmpty()) break
    }

    val last = found.lastOrNull()?.first ?: 0
    if (found.isNotEmpty()) {
      val kind = if (better) "better" else "missing"
      val message = Component.literal("${found.size} $kind max level books in $last rerolls:")
      for ((rerolls, book) in found) {
        message.append("\n$rerolls: ").append(book.describe())
        if (better) message.append(comparison(book, owned))
      }
      source.sendSuccess({ message }, false)
    }
    if (missing.isEmpty()) return last

    val message = Component.literal(
                    (if (better) "None better" else "Not") +
                            " in the next $MAX_REROLLS_ALL rerolls: "
            )
    missing.forEachIndexed { index, enchantment ->
      if (index > 0) message.append(", ")
      message.append(enchantment.value().description())
    }
    source.sendFailure(message)
    return 0
  }

  /**
   * Tells when the first [wanted] book comes, followed by its [note], or that there's [none]. With
   * [skip], also uses up the rerolls before it. The command's result is the number of rerolls the
   * book was away, or 0 if there's no such book.
   */
  private fun find(
          source: CommandSourceStack,
          skip: Boolean,
          none: MutableComponent,
          wanted: (Book) -> Boolean,
          note: (Book) -> Component
  ): Int {
    val type = villagerType(source)
    val librarians = librarians(source, type) ?: return 0

    librarians.take(MAX_REROLLS).forEachIndexed { index, offers ->
      val book = Books.of(offers).firstOrNull(wanted) ?: return@forEachIndexed
      val rerolls = index + 1
      if (skip) {
        TradePredictor.skip(source.level, source.position, type, index)
        val message =
                Component.literal("Skipped $index ${unit(index)}, next is ")
                        .append(book.describe())
                        .append(note(book))
        // Told to other operators too, since it changes every player's rerolls
        source.sendSuccess({ message }, true)
        return rerolls
      }
      source.sendSuccess(
              { book.describe().append(", in $rerolls ${unit(rerolls)}").append(note(book)) },
              false
      )
      return rerolls
    }

    source.sendFailure(none.append(" in the next $MAX_REROLLS rerolls"))
    return 0
  }

  private fun unit(rerolls: Int) = if (rerolls == 1) "reroll" else "rerolls"

  /** The librarians to come, or null after telling that they can't be predicted. */
  private fun librarians(
          source: CommandSourceStack,
          type: Holder<VillagerType> = villagerType(source)
  ): Sequence<MerchantOffers>? {
    val librarians = TradePredictor.librarians(source.level, source.position, type)
    if (librarians == null) {
      source.sendFailure(Component.literal("A datapack makes librarian trades unpredictable"))
    }
    return librarians
  }

  /** The type of the villager being rerolled: the nearest one, or else one born here. */
  private fun villagerType(source: CommandSourceStack): Holder<VillagerType> {
    val pos = source.position
    val range = AABB.ofSize(pos, 2 * VILLAGER_RANGE, 2 * VILLAGER_RANGE, 2 * VILLAGER_RANGE)
    source.level
            .getEntitiesOfClass(Villager::class.java, range)
            .minByOrNull { it.distanceToSqr(pos) }
            ?.let { return it.villagerData.type() }

    val biome = source.level.getBiome(BlockPos.containing(pos))
    return source.level
            .registryAccess()
            .lookupOrThrow(Registries.VILLAGER_TYPE)
            .getOrThrow(VillagerType.byBiome(biome))
  }
}
