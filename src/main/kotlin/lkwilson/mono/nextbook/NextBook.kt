package lkwilson.mono.nextbook

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback

object NextBook {
  fun register() {
    CommandRegistrationCallback.EVENT.register { dispatcher, _, _ ->
      dispatcher.register(NextBookCommand.create())
    }
  }
}
