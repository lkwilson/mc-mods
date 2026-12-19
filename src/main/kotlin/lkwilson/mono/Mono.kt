package lkwilson.mono

import lkwilson.mono.irontrades.IronTrades
import lkwilson.mono.nextbook.NextBook
import net.fabricmc.api.ModInitializer

/** Registers every feature. Each one has a package of its own. */
object Mono : ModInitializer {
  override fun onInitialize() {
    IronTrades.register()
    NextBook.register()
  }
}
