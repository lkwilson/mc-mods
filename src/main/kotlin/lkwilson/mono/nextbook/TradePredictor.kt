package lkwilson.mono.nextbook

import net.minecraft.core.Holder
import net.minecraft.core.registries.Registries
import net.minecraft.nbt.NbtOps
import net.minecraft.resources.Identifier
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.util.RandomSource
import net.minecraft.util.Unit as MinecraftUnit
import net.minecraft.world.RandomSequence
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.npc.villager.AbstractVillager
import net.minecraft.world.entity.npc.villager.Villager
import net.minecraft.world.entity.npc.villager.VillagerProfession
import net.minecraft.world.entity.npc.villager.VillagerType
import net.minecraft.world.item.trading.MerchantOffers
import net.minecraft.world.level.storage.loot.LootContext
import net.minecraft.world.level.storage.loot.LootParams
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets
import net.minecraft.world.level.storage.loot.parameters.LootContextParams
import net.minecraft.world.phys.Vec3

object TradePredictor {
  /**
   * The first-level trades of the librarians to come, soonest first and without end. They're rolled
   * by Minecraft's own code on a copy of its random sequence, so looking ahead changes nothing.
   *
   * Only holds if they're all of the given [type], since a datapack can give each type its own
   * trades. Null if a datapack made the trades unpredictable by not using a random sequence.
   */
  fun librarians(
          level: ServerLevel,
          pos: Vec3,
          type: Holder<VillagerType>
  ): Sequence<MerchantOffers>? = roll(level, pos, type) { copySequence(level.server, it) }

  /**
   * Uses up the first-level trades of the next [count] librarians, as if they had rolled them. Takes
   * the same arguments as [librarians], whose later trades then come first.
   */
  fun skip(level: ServerLevel, pos: Vec3, type: Holder<VillagerType>, count: Int) {
    // Each one is only rolled once it's reached, so this rolls exactly that many
    roll(level, pos, type, level.server::getRandomSequence)?.take(count)?.forEach { _ -> }
  }

  /** Rolls trades without end, drawing from what [randomOf] gives for the random sequence's id. */
  private fun roll(
          level: ServerLevel,
          pos: Vec3,
          type: Holder<VillagerType>,
          randomOf: (Identifier) -> RandomSource
  ): Sequence<MerchantOffers>? {
    val registries = level.registryAccess()
    val librarian =
            registries.lookupOrThrow(Registries.VILLAGER_PROFESSION)
                    .getOrThrow(VillagerProfession.LIBRARIAN)
    val tradeSetKey = librarian.value().getTrades(1) ?: return null
    val tradeSet =
            registries.lookupOrThrow(Registries.TRADE_SET).getOptional(tradeSetKey).orElse(null)
                    ?: return null
    val sequence = tradeSet.randomSequence().orElse(null) ?: return null

    // Stands in for the future librarians and is never added to the world
    val villager = Villager(EntityTypes.VILLAGER, level)
    villager.setPos(pos)
    villager.villagerData = villager.villagerData.withType(type).withProfession(librarian)

    // From here on this is AbstractVillager.addOffersFromTradeSet, but with the given random
    val params =
            LootParams.Builder(level)
                    .withParameter(LootContextParams.ORIGIN, pos)
                    .withParameter(LootContextParams.THIS_ENTITY, villager)
                    .withParameter(
                            LootContextParams.ADDITIONAL_COST_COMPONENT_ALLOWED,
                            MinecraftUnit.INSTANCE
                    )
                    .create(LootContextParamSets.VILLAGER_TRADE)
    val random = randomOf(sequence)
    return generateSequence {
      val context =
              LootContext.Builder(params)
                      .withOptionalRandomSource(random)
                      .create(tradeSet.randomSequence())
      val offers = MerchantOffers()
      val count = tradeSet.calculateNumberOfTrades(context)
      if (tradeSet.allowDuplicates()) {
        AbstractVillager.addOffersFromItemListings(context, offers, tradeSet.trades(), count)
      } else {
        AbstractVillager.addOffersFromItemListingsWithoutDuplicates(
                context,
                offers,
                tradeSet.trades(),
                count
        )
      }
      offers
    }
  }

  /** Copies a sequence the way it's saved to disk, which is all that its future depends on. */
  private fun copySequence(server: MinecraftServer, id: Identifier): RandomSource {
    // Creates the sequence if nothing has used it yet, but draws nothing from it
    server.getRandomSequence(id)
    lateinit var sequence: RandomSequence
    server.randomSequences.forAllSequences { key, value -> if (key == id) sequence = value }

    val saved = RandomSequence.CODEC.encodeStart(NbtOps.INSTANCE, sequence).getOrThrow()
    return RandomSequence.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow().random()
  }
}
