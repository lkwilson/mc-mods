package lkwilson.mono.nextbook

import com.mojang.brigadier.builder.LiteralArgumentBuilder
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
import net.minecraft.world.phys.AABB

/**
 * - `/nextbook`: the next max level book that nobody nearby sells, or not as cheaply
 * - `/nextbook <enchantment> better`: the same, for one enchantment
 * - `/nextbook <enchantment>`: the next such book, at any level and cost
 */
object NextBookCommand {
  /** Far more than it takes to see every book, so one not found by then probably isn't sold. */
  const val MAX_REROLLS = 1000

  /** How far to look for villagers that already sell a book, enough for a trading hall. */
  const val OWNED_RANGE = 64.0

  private const val VILLAGER_RANGE = 16.0
  private val PERMISSION = Identifier.fromNamespaceAndPath("nextbook", "command")

  fun create(): LiteralArgumentBuilder<CommandSourceStack> =
          Commands.literal("nextbook")
                  .requires(PermissionPredicates.require(PERMISSION, PermissionLevel.GAMEMASTERS))
                  .executes { findBetter(it.source, null) }
                  .then(
                          Commands.argument(
                                          "enchantment",
                                          ResourceArgument.resource(Registries.ENCHANTMENT)
                                  )
                                  .executes {
                                    findAny(
                                            it.source,
                                            ResourceArgument.getEnchantment(it, "enchantment")
                                    )
                                  }
                                  .then(
                                          Commands.literal("better").executes {
                                            findBetter(
                                                    it.source,
                                                    ResourceArgument.getEnchantment(
                                                            it,
                                                            "enchantment"
                                                    )
                                            )
                                          }
                                  )
                  )

  private fun findAny(source: CommandSourceStack, enchantment: Holder<Enchantment>): Int =
          find(
                  source,
                  Component.literal("No ").append(enchantment.value().description()),
                  { it.enchantment == enchantment },
                  { Component.empty() }
          )

  /** Looks at every enchantment except curses if [enchantment] is null. */
  private fun findBetter(source: CommandSourceStack, enchantment: Holder<Enchantment>?): Int {
    val owned = Books.nearby(source.level, source.position, OWNED_RANGE)
    val name = enchantment?.value()?.description() ?: Component.literal("book")
    return find(
            source,
            Component.literal("No better ").append(name),
            { book ->
              val wanted =
                      if (enchantment == null) !book.enchantment.`is`(EnchantmentTags.CURSE)
                      else book.enchantment == enchantment
              val current = owned[book.enchantment]
              wanted && book.isMaxLevel && (current == null || book.cost < current.book.cost)
            },
            { book ->
              val current = owned[book.enchantment]
              Component.literal(
                      if (current == null) " (nobody nearby sells it)"
                      else " (replaces the one @ ${current.book.cost} at ${current.pos.toShortString()})"
              )
            }
    )
  }

  /**
   * Tells when the first [wanted] book comes, followed by its [note], or that there's [none]. The
   * command's result is the number of rerolls, or 0 if there's no such book.
   */
  private fun find(
          source: CommandSourceStack,
          none: MutableComponent,
          wanted: (Book) -> Boolean,
          note: (Book) -> Component
  ): Int {
    val librarians =
            TradePredictor.librarians(source.level, source.position, villagerType(source))
    if (librarians == null) {
      source.sendFailure(Component.literal("A datapack makes librarian trades unpredictable"))
      return 0
    }

    librarians.take(MAX_REROLLS).forEachIndexed { index, offers ->
      val book = Books.of(offers).firstOrNull(wanted) ?: return@forEachIndexed
      val rerolls = index + 1
      val unit = if (rerolls == 1) "reroll" else "rerolls"
      source.sendSuccess(
              { book.describe().append(", in $rerolls $unit").append(note(book)) },
              false
      )
      return rerolls
    }

    source.sendFailure(none.append(" in the next $MAX_REROLLS rerolls"))
    return 0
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
