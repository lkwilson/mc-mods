package lkwilson.mono.irontrades

import com.mojang.brigadier.builder.LiteralArgumentBuilder
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.server.permissions.PermissionLevel

/** `/irontrades` tells whether it's on, `/irontrades on` and `/irontrades off` change it. */
object IronTradesCommand {
  private val PERMISSION = Identifier.fromNamespaceAndPath("irontrades", "command")

  fun create(): LiteralArgumentBuilder<CommandSourceStack> =
          Commands.literal("irontrades")
                  .requires(PermissionPredicates.require(PERMISSION, PermissionLevel.GAMEMASTERS))
                  .executes { tell(it.source) }
                  .then(Commands.literal("on").executes { set(it.source, true) })
                  .then(Commands.literal("off").executes { set(it.source, false) })

  private fun set(source: CommandSourceStack, on: Boolean): Int {
    IronTrades.enable(on)
    return tell(source)
  }

  private fun tell(source: CommandSourceStack): Int {
    val on = IronTrades.enabled
    source.sendSuccess({ Component.literal("irontrades is ${if (on) "on" else "off"}") }, false)
    return if (on) 1 else 0
  }
}
