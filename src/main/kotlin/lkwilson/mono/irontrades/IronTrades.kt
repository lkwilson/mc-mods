package lkwilson.mono.irontrades

import java.util.Properties
import kotlin.io.path.createParentDirectories
import kotlin.io.path.exists
import kotlin.io.path.inputStream
import kotlin.io.path.outputStream
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.npc.villager.Villager
import net.minecraft.world.inventory.MerchantMenu
import net.minecraft.world.item.Items
import net.minecraft.world.item.trading.MerchantOffer

/**
 * When a player sells a villager all the iron it buys, this opens the trades of the next villager in
 * reach that still buys iron. It does nothing unless it's turned on with
 * [IronTradesCommand].
 */
object IronTrades {
  // Not a gamerule, since Fabric syncs those and players can join without the mod
  private val CONFIG = FabricLoader.getInstance().configDir.resolve("mono.properties")
  private const val KEY = "irontrades"

  var enabled = false
    private set

  private class SoldOut(val villager: Villager, val offer: MerchantOffer)

  /** Who sold out a villager in this tick. */
  private val soldOut = mutableMapOf<ServerPlayer, SoldOut>()

  fun register() {
    enabled = load()
    CommandRegistrationCallback.EVENT.register { dispatcher, _, _ ->
      dispatcher.register(IronTradesCommand.create())
    }
    // The click that sold it out is still using the old screen, so this waits for it to finish
    ServerTickEvents.END_SERVER_TICK.register {
      val players = soldOut.toMap()
      soldOut.clear()
      players.forEach { (player, last) -> openNext(player, last) }
    }
  }

  /** Turns it on or off, also after a restart. */
  fun enable(on: Boolean) {
    val config = read()
    config.setProperty(KEY, on.toString())
    CONFIG.createParentDirectories().outputStream().use { config.store(it, null) }
    enabled = on
  }

  /** Whether the config file has it on. */
  fun load(): Boolean = read().getProperty(KEY).toBoolean()

  private fun read() =
          Properties().apply { if (CONFIG.exists()) CONFIG.inputStream().use { load(it) } }

  fun onTrade(villager: Villager, offer: MerchantOffer) {
    val player = villager.tradingPlayer as? ServerPlayer ?: return
    if (enabled && buysIron(offer) && offer.isOutOfStock) soldOut[player] = SoldOut(villager, offer)
  }

  private fun buysIron(offer: MerchantOffer) =
          offer.baseCostA.`is`(Items.IRON_INGOT) && offer.itemCostB.isEmpty

  /** The index of its iron trade, if that's in stock. */
  private fun ironTrade(villager: Villager): Int? =
          // Not getOffers(), which would roll the trades of a villager that has none yet
          villager.offers?.indexOfFirst { buysIron(it) && !it.isOutOfStock }?.takeIf { it >= 0 }

  private fun openNext(player: ServerPlayer, last: SoldOut) {
    val menu = player.containerMenu as? MerchantMenu ?: return
    if (last.villager.tradingPlayer !== player) return

    // Includes what's still in the payment slots
    val iron = menu.slots.map { it.item }.filter { it.`is`(Items.IRON_INGOT) }.sumOf { it.count }
    if (iron < last.offer.costA.count) return

    val next = findNext(player) ?: return
    // Unlike closeContainer(), this doesn't tell the client, which would move its cursor to the
    // center. It also puts the items in the payment slots back.
    player.doCloseContainer()
    next.mobInteract(player, InteractionHand.MAIN_HAND)

    // The same as the player clicking on the trade
    val nextMenu = player.containerMenu as? MerchantMenu ?: return
    val trade = ironTrade(next) ?: return
    nextMenu.setSelectionHint(trade)
    nextMenu.tryMoveItems(trade)
    nextMenu.broadcastChanges()
  }

  private fun findNext(player: ServerPlayer): Villager? {
    val range = player.entityInteractionRange()
    return player.level()
            .getEntitiesOfClass(
                    Villager::class.java,
                    player.boundingBox.inflate(range + player.eyeHeight)
            ) {
              it.isAlive &&
                      !it.isTrading &&
                      !it.isSleeping &&
                      !it.isBaby &&
                      player.isWithinEntityInteractionRange(it, 0.0) &&
                      ironTrade(it) != null
            }
            .minByOrNull { it.distanceToSqr(player) }
  }
}
