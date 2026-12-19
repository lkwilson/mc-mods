package lkwilson.mono.irontrades.mixin

import lkwilson.mono.irontrades.IronTrades
import net.minecraft.world.entity.npc.villager.AbstractVillager
import net.minecraft.world.entity.npc.villager.Villager
import net.minecraft.world.item.trading.MerchantOffer
import org.spongepowered.asm.mixin.Mixin
import org.spongepowered.asm.mixin.injection.At
import org.spongepowered.asm.mixin.injection.Inject
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo

@Mixin(AbstractVillager::class)
abstract class AbstractVillagerMixin {
  @Inject(method = ["notifyTrade"], at = [At("TAIL")])
  private fun afterTrade(offer: MerchantOffer, info: CallbackInfo) {
    val villager = (this as Any) as? Villager ?: return
    IronTrades.onTrade(villager, offer)
  }
}
