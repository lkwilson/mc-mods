package lkwilson.mono.irontrades

import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.npc.villager.Villager
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.inventory.MerchantMenu
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.trading.ItemCost
import net.minecraft.world.item.trading.MerchantOffer
import net.minecraft.world.item.trading.MerchantOffers
import net.minecraft.world.phys.Vec3

class IronTradesGameTest {
  @GameTest
  fun isOffByDefault(helper: GameTestHelper) {
    helper.assertFalse(IronTrades.enabled, "it's on")
    stays(helper, Items.IRON_INGOT, 100, 4, on = false)
  }

  @GameTest
  fun opensTheNextVillager(helper: GameTestHelper) {
    val player = player(helper, Items.IRON_INGOT, 100)
    val first = villager(helper, 2, Items.IRON_INGOT)
    // Nearer than the next one, but none of them can trade iron
    val coal = villager(helper, 3, Items.COAL)
    val empty = villager(helper, 3, Items.IRON_INGOT).apply { offers!!.last().setToOutOfStock() }
    val baby = villager(helper, 3, Items.IRON_INGOT).apply { isBaby = true }
    val next = villager(helper, 4, Items.IRON_INGOT)

    sellAll(helper, player, first)
    helper.runAfterDelay(2) {
      helper.assertTrue(next.tradingPlayer === player, "the next villager isn't trading")
      for (other in listOf(first, coal, empty, baby)) {
        helper.assertFalse(other.isTrading, "another villager is trading")
      }
      val menu = player.containerMenu as MerchantMenu
      helper.assertValueEqual(menu.getSlot(0).item.count, 52, "iron in the payment slot")
      helper.assertTrue(menu.getSlot(2).item.`is`(Items.EMERALD), "no emerald to take")
      helper.assertValueEqual(player.inventory.countItem(Items.EMERALD), 12, "emeralds")

      // Sells out the second one too, with nobody left after it
      click(helper, player)
      helper.runAfterDelay(2) {
        helper.assertTrue(next.tradingPlayer === player, "left the last villager")
        helper.assertValueEqual(player.inventory.countItem(Items.EMERALD), 24, "all emeralds")
        finish(helper, player)
      }
    }
  }

  @GameTest
  fun staysWithoutEnoughIron(helper: GameTestHelper) {
    stays(helper, Items.IRON_INGOT, 51, 4)
  }

  @GameTest
  fun staysForOtherItems(helper: GameTestHelper) {
    stays(helper, Items.COAL, 100, 4)
  }

  @GameTest
  fun staysWhenOutOfReach(helper: GameTestHelper) {
    stays(helper, Items.IRON_INGOT, 100, 12)
  }

  @GameTest
  fun canOpenSoldOutVillagers(helper: GameTestHelper) {
    val player = player(helper, Items.IRON_INGOT, 100)
    val first = villager(helper, 2, Items.IRON_INGOT).apply { offers!!.last().setToOutOfStock() }
    villager(helper, 4, Items.IRON_INGOT)
    first.mobInteract(player, InteractionHand.MAIN_HAND)
    helper.runAfterDelay(2) {
      helper.assertTrue(first.tradingPlayer === player, "left a villager that was sold out before")
      finish(helper, player)
    }
  }

  private fun stays(helper: GameTestHelper, item: Item, count: Int, nextX: Int, on: Boolean = true) {
    val player = player(helper, item, count)
    val first = villager(helper, 2, item)
    val next = villager(helper, nextX, item)
    sellAll(helper, player, first, on)
    helper.runAfterDelay(2) {
      helper.assertTrue(first.tradingPlayer === player, "left the first villager")
      helper.assertFalse(next.isTrading, "the next villager is trading")
      finish(helper, player)
    }
  }

  private fun player(helper: GameTestHelper, item: Item, count: Int): ServerPlayer {
    val player = helper.makeMockServerPlayerInLevel()
    val pos = helper.absoluteVec(Vec3.atBottomCenterOf(BlockPos(2, 1, 2)))
    player.snapTo(pos.x, pos.y, pos.z)
    player.inventory.clearContent()
    player.inventory.add(ItemStack(item, minOf(count, 64)))
    if (count > 64) player.inventory.add(ItemStack(item, count - 64))
    return player
  }

  /** Has another trade first, so that the [item] isn't what's selected by default. */
  private fun villager(helper: GameTestHelper, x: Int, item: Item): Villager {
    val villager = helper.spawn(EntityTypes.VILLAGER, BlockPos(x, 1, 3))
    villager.isNoAi = true
    villager.isNoGravity = true
    villager.offers =
            MerchantOffers().apply {
              add(MerchantOffer(ItemCost(Items.EMERALD, 5), ItemStack(Items.BELL), 12, 1, 0f))
              add(MerchantOffer(ItemCost(item, 4), ItemStack(Items.EMERALD), 12, 1, 0f))
            }
    return villager
  }

  private fun sellAll(
          helper: GameTestHelper,
          player: ServerPlayer,
          villager: Villager,
          on: Boolean = true
  ) {
    villager.mobInteract(player, InteractionHand.MAIN_HAND)
    val menu = player.containerMenu as MerchantMenu
    menu.setSelectionHint(1)
    menu.tryMoveItems(1)
    click(helper, player, on)
    helper.assertTrue(villager.offers!!.last().isOutOfStock, "didn't sell out")
  }

  /** Shift clicks the result. It's only turned on during the click, as the tests share it. */
  private fun click(helper: GameTestHelper, player: ServerPlayer, on: Boolean = true) {
    if (on) turn(helper, true)
    player.containerMenu.clicked(2, 0, ContainerInput.QUICK_MOVE, player)
    if (on) turn(helper, false)
  }

  private fun turn(helper: GameTestHelper, on: Boolean) {
    val server = helper.level.server
    server.commands.performPrefixedCommand(
            server.createCommandSourceStack()!!,
            "irontrades ${if (on) "on" else "off"}"
    )
    helper.assertValueEqual(IronTrades.enabled, on, "enabled")
    helper.assertValueEqual(IronTrades.load(), on, "enabled in the config file")
  }

  private fun finish(helper: GameTestHelper, player: ServerPlayer) {
    player.doCloseContainer()
    helper.level.server.playerList.remove(player)
    helper.succeed()
  }
}
