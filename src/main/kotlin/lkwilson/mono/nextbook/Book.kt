package lkwilson.mono.nextbook

import net.minecraft.core.BlockPos
import net.minecraft.core.Holder
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.npc.villager.Villager
import net.minecraft.world.item.Items
import net.minecraft.world.item.enchantment.Enchantment
import net.minecraft.world.item.enchantment.EnchantmentHelper
import net.minecraft.world.item.trading.MerchantOffers
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3

/** An enchanted book for sale. The [cost] is in emeralds, before discounts and price increases. */
data class Book(val enchantment: Holder<Enchantment>, val level: Int, val cost: Int) {
  val isMaxLevel
    get() = level >= enchantment.value().maxLevel

  /** Such as "Mending 1/1 @ 12". */
  fun describe(): MutableComponent =
          Component.empty()
                  .append(enchantment.value().description())
                  .append(" $level/${enchantment.value().maxLevel} @ $cost")
}

/** A [book] sold by a villager at [pos]. */
data class OwnedBook(val book: Book, val pos: BlockPos)

object Books {
  fun of(offers: MerchantOffers): List<Book> =
          offers.filter { it.result.`is`(Items.ENCHANTED_BOOK) }.flatMap { offer ->
            EnchantmentHelper.getEnchantmentsForCrafting(offer.result).entrySet().map {
              Book(it.key, it.intValue, offer.baseCostA.count)
            }
          }

  /** The cheapest max level book of each enchantment sold within [range] blocks of [pos]. */
  fun nearby(level: ServerLevel, pos: Vec3, range: Double): Map<Holder<Enchantment>, OwnedBook> =
          level.getEntitiesOfClass(
                          Villager::class.java,
                          AABB.ofSize(pos, 2 * range, 2 * range, 2 * range)
                  )
                  .flatMap { villager ->
                    // The field, since getOffers() would use up a reroll if there are no trades yet
                    val offers: MerchantOffers? = villager.offers
                    of(offers ?: MerchantOffers()).map { OwnedBook(it, villager.blockPosition()) }
                  }
                  .filter { it.book.isMaxLevel }
                  .groupBy { it.book.enchantment }
                  .mapValues { (_, owned) -> owned.minBy { it.book.cost } }
}
