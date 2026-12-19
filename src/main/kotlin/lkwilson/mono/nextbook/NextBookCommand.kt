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
import net.minecraft.resources.Identifier
import net.minecraft.server.permissions.PermissionLevel
import net.minecraft.world.entity.npc.villager.Villager
import net.minecraft.world.entity.npc.villager.VillagerType
import net.minecraft.world.item.enchantment.Enchantment
import net.minecraft.world.item.enchantment.EnchantmentHelper
import net.minecraft.world.item.trading.MerchantOffers
import net.minecraft.world.phys.AABB

/** `/nextbook <enchantment>`: how many rerolls until a new librarian sells it, at any level. */
object NextBookCommand {
  /** Far more than it takes to see every book, so one not found by then probably isn't sold. */
  const val MAX_REROLLS = 1000

  private const val VILLAGER_RANGE = 16.0
  private val PERMISSION = Identifier.fromNamespaceAndPath("nextbook", "command")

  fun create(): LiteralArgumentBuilder<CommandSourceStack> =
          Commands.literal("nextbook")
                  .requires(PermissionPredicates.require(PERMISSION, PermissionLevel.GAMEMASTERS))
                  .then(
                          Commands.argument(
                                          "enchantment",
                                          ResourceArgument.resource(Registries.ENCHANTMENT)
                                  )
                                  .executes {
                                    run(it.source, ResourceArgument.getEnchantment(it, "enchantment"))
                                  }
                  )

  /** The command's result is the number of rerolls, or 0 if there's no such book. */
  private fun run(source: CommandSourceStack, enchantment: Holder<Enchantment>): Int {
    val librarians =
            TradePredictor.librarians(source.level, source.position, villagerType(source))
    if (librarians == null) {
      source.sendFailure(Component.literal("A datapack makes librarian trades unpredictable"))
      return 0
    }

    librarians.take(MAX_REROLLS).forEachIndexed { index, offers ->
      val book = describe(offers, enchantment) ?: return@forEachIndexed
      val rerolls = index + 1
      val unit = if (rerolls == 1) "reroll" else "rerolls"
      source.sendSuccess({ book.append(", in $rerolls $unit") }, false)
      return rerolls
    }

    source.sendFailure(
            Component.literal("No ")
                    .append(enchantment.value().description())
                    .append(" in the next $MAX_REROLLS rerolls")
    )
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

  private fun describe(offers: MerchantOffers, enchantment: Holder<Enchantment>) =
          offers.firstNotNullOfOrNull { offer ->
            val level =
                    EnchantmentHelper.getEnchantmentsForCrafting(offer.result).getLevel(enchantment)
            if (level == 0) null
            else {
              val max = enchantment.value().maxLevel
              Component.empty()
                      .append(enchantment.value().description())
                      .append(" $level/$max @ ${offer.baseCostA.count}")
            }
          }
}
