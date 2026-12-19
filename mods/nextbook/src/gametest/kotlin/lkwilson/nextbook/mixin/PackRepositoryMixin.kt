package lkwilson.nextbook.mixin

import com.llamalad7.mixinextras.injector.ModifyReturnValue
import net.minecraft.server.packs.repository.PackRepository
import org.spongepowered.asm.mixin.Mixin
import org.spongepowered.asm.mixin.injection.At

/**
 * The game test server turns on every datapack it finds, even experimental ones. This hides
 * trade_rebalance from it unless the run asks for it, since real servers don't have it on.
 */
@Mixin(PackRepository::class)
abstract class PackRepositoryMixin {
  @ModifyReturnValue(method = ["getAvailableIds"], at = [At("RETURN")])
  private fun hideTradeRebalance(ids: Collection<String>): Collection<String> =
          if (java.lang.Boolean.getBoolean("nextbook.test.rebalance")) ids
          else ids - "trade_rebalance"
}
