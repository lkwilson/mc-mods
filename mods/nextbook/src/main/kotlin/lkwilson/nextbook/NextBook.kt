package lkwilson.nextbook

import net.fabricmc.api.ModInitializer
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback

object NextBook : ModInitializer {
  override fun onInitialize() {
    CommandRegistrationCallback.EVENT.register { dispatcher, _, _ ->
      dispatcher.register(NextBookCommand.create())
    }
  }
}
