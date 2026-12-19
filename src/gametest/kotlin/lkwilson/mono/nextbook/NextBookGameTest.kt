package lkwilson.mono.nextbook

import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.commands.CommandSource
import net.minecraft.core.BlockPos
import net.minecraft.core.Holder
import net.minecraft.core.registries.Registries
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceKey
import net.minecraft.server.permissions.LevelBasedPermissionSet
import net.minecraft.tags.EnchantmentTags
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.npc.villager.Villager
import net.minecraft.world.entity.npc.villager.VillagerProfession
import net.minecraft.world.entity.npc.villager.VillagerType
import net.minecraft.world.item.Items
import net.minecraft.world.item.enchantment.Enchantment
import net.minecraft.world.item.enchantment.EnchantmentHelper
import net.minecraft.world.item.enchantment.EnchantmentInstance
import net.minecraft.world.item.enchantment.Enchantments
import net.minecraft.world.item.trading.ItemCost
import net.minecraft.world.item.trading.MerchantOffer
import net.minecraft.world.item.trading.MerchantOffers
import net.minecraft.world.phys.Vec3

/** Each test does everything in one tick, so no other test can roll trades in the middle of it. */
class NextBookGameTest {
  @GameTest
  fun usesTheExpectedTrades(helper: GameTestHelper) {
    val packs = helper.level.server.packRepository.selectedIds
    helper.assertValueEqual("trade_rebalance" in packs, REBALANCE, "trade_rebalance is on")
    helper.succeed()
  }

  @GameTest
  fun predictsTheNextLibrarians(helper: GameTestHelper) {
    val types = helper.level.registryAccess().lookupOrThrow(Registries.VILLAGER_TYPE).listElements()
    for (type in types.toList()) {
      val predicted = predict(helper, type)
      helper.assertValueEqual(predict(helper, type), predicted, "second prediction for $type")
      val actual = List(predicted.size) { describe(createLibrarian(helper, type)) }
      println("nextbook-test ${type.key().identifier()}: $actual")
      helper.assertValueEqual(actual, predicted, "trades of $type")
      helper.assertTrue(actual.toSet().size > 1, "every librarian of $type was the same")
    }
    helper.succeed()
  }

  @GameTest
  fun commandCountsRerolls(helper: GameTestHelper) {
    // Sold by plains villagers at the first level with and without trade_rebalance
    val messages = mutableListOf<String>()
    val rerolls = run(helper, "nextbook smite", messages)
    println("nextbook-test command: $messages")
    val (level, cost, count) =
            Regex("""Smite (\d)/5 @ (\d+), in (\d+) rerolls?""")
                    .matchEntire(messages.single())!!
                    .destructured
    helper.assertValueEqual(rerolls, count.toInt(), "command result")

    val plains = type(helper, VillagerType.PLAINS)
    val librarians = List(rerolls) { createLibrarian(helper, plains) }
    val smites = librarians.map { offers -> offers.firstOrNull { smiteLevel(it) > 0 } }
    helper.assertTrue(smites.dropLast(1).all { it == null }, "smite came early")
    helper.assertValueEqual(smiteLevel(smites.last()!!), level.toInt(), "smite level")
    helper.assertValueEqual(smites.last()!!.baseCostA.count, cost.toInt(), "smite cost")
    helper.succeed()
  }

  @GameTest
  fun findsBetterBooks(helper: GameTestHelper) {
    val messages = mutableListOf<String>()
    val rerolls = run(helper, "nextbook", messages)
    println("nextbook-test better: $messages")
    helper.assertTrue(messages.single().endsWith(" (nobody nearby sells it)"), "note: $messages")

    // The first max level book, whatever it is
    val plains = type(helper, VillagerType.PLAINS)
    val pos = helper.absoluteVec(Vec3.atCenterOf(SPAWN))
    val upcoming =
            TradePredictor.librarians(helper.level, pos, plains)!!
                    .take(NextBookCommand.MAX_REROLLS)
                    .map { offers ->
                      Books.of(offers).filter {
                        it.isMaxLevel && !it.enchantment.`is`(EnchantmentTags.CURSE)
                      }
                    }
                    .toList()
    helper.assertValueEqual(rerolls, upcoming.indexOfFirst { it.isNotEmpty() } + 1, "rerolls")
    val book = upcoming[rerolls - 1].first()
    val id = book.enchantment.unwrapKey().get().identifier()

    // Sold nearby for more, so it's still better
    messages.clear()
    val dearer = sell(helper, book.copy(cost = book.cost + 1))
    val at = dearer.blockPosition().toShortString()
    for (command in listOf("nextbook", "nextbook $id better")) {
      helper.assertValueEqual(run(helper, command, messages), rerolls, "$command when dearer")
    }
    helper.assertTrue(
            messages.all { it.endsWith(" (replaces the one @ ${book.cost + 1} at $at)") },
            "notes: $messages"
    )

    // Sold nearby for the same, so only a cheaper one is better, even with the dearer one around
    val same = sell(helper, book)
    val cheaper =
            upcoming.indexOfFirst { books ->
              books.any { it.enchantment == book.enchantment && it.cost < book.cost }
            } + 1
    helper.assertValueEqual(run(helper, "nextbook $id better", messages), cheaper, "cheaper")
    val other =
            upcoming.indexOfFirst { books ->
              books.any { it.enchantment != book.enchantment || it.cost < book.cost }
            } + 1
    helper.assertValueEqual(run(helper, "nextbook", messages), other, "other")
    dearer.discard()
    same.discard()

    // A lower level doesn't count as having it
    if (book.enchantment.value().maxLevel > 1) {
      val lower = sell(helper, book.copy(level = 1, cost = 1))
      helper.assertValueEqual(run(helper, "nextbook", messages), rerolls, "with a lower level")
      lower.discard()
    }
    helper.succeed()
  }

  @GameTest
  fun findsAllMissingBooks(helper: GameTestHelper) {
    val messages = mutableListOf<String>()
    val start = System.nanoTime()
    val rerolls = run(helper, "nextbook all", messages)
    println("nextbook-test all: ${(System.nanoTime() - start) / 1_000_000} ms $messages")

    // The first max level book of each enchantment
    val pos = helper.absoluteVec(Vec3.atCenterOf(SPAWN))
    val first = linkedMapOf<Holder<Enchantment>, Pair<Int, Book>>()
    TradePredictor.librarians(helper.level, pos, type(helper, VillagerType.PLAINS))!!
            .take(NextBookCommand.MAX_REROLLS_ALL)
            .forEachIndexed { index, offers ->
              for (book in Books.of(offers)) {
                if (book.isMaxLevel && !book.enchantment.`is`(EnchantmentTags.CURSE)) {
                  first.putIfAbsent(book.enchantment, index + 1 to book)
                }
              }
            }
    fun lines(books: Collection<Pair<Int, Book>>) =
            listOf("${books.size} missing max level books in ${books.last().first} rerolls:") +
                    books.map { (count, book) -> "$count: ${book.describe().string}" }
    helper.assertValueEqual(messages.first().lines(), lines(first.values), "list")
    // Plains villagers only sell some of the books with trade_rebalance
    helper.assertValueEqual(messages.size, if (REBALANCE) 2 else 1, "number of messages")
    helper.assertValueEqual(rerolls, if (REBALANCE) 0 else first.values.last().first, "result")

    // Having the last one leaves the rest
    val villagers = mutableListOf(sell(helper, first.values.last().second))
    messages.clear()
    run(helper, "nextbook all", messages)
    helper.assertValueEqual(
            messages.first().lines(),
            lines(first.values.toList().dropLast(1)),
            "list without the last one"
    )

    if (!REBALANCE) {
      first.values.toList().dropLast(1).mapTo(villagers) { sell(helper, it.second) }
      messages.clear()
      helper.assertValueEqual(run(helper, "nextbook all", messages), 0, "result with every book")
      helper.assertValueEqual(
              messages.toList(),
              listOf("Villagers nearby sell every book at its max level"),
              "messages with every book"
      )
    }
    villagers.forEach { it.discard() }
    helper.succeed()
  }

  @GameTest
  fun findsAllBetterBooks(helper: GameTestHelper) {
    val pos = helper.absoluteVec(Vec3.atCenterOf(SPAWN))
    val upcoming =
            TradePredictor.librarians(helper.level, pos, type(helper, VillagerType.PLAINS))!!
                    .take(NextBookCommand.MAX_REROLLS_ALL)
                    .flatMapIndexed { index, offers -> Books.of(offers).map { index + 1 to it } }
                    .filter { (_, book) ->
                      book.isMaxLevel && !book.enchantment.`is`(EnchantmentTags.CURSE)
                    }
                    .toList()
    val first = upcoming.distinctBy { it.second.enchantment }

    // One that gets cheaper later on, and one that's as cheap as it ever gets
    val (dear, cheaper) =
            first.firstNotNullOf { (_, book) ->
              upcoming.firstOrNull { (_, other) ->
                        other.enchantment == book.enchantment && other.cost < book.cost
                      }
                      ?.let { book to it }
            }
    val cheapest = first.last { it.second.enchantment != dear.enchantment }.second.copy(cost = 1)
    val villagers = listOf(sell(helper, dear), sell(helper, cheapest))
    val at = villagers.first().blockPosition().toShortString()

    val expected =
            (first.filter { (_, book) ->
                      book.enchantment != dear.enchantment &&
                              book.enchantment != cheapest.enchantment
                    } + cheaper)
                    .sortedBy { it.first }
    val messages = mutableListOf<String>()
    val result = run(helper, "nextbook all better", messages)
    println("nextbook-test all better: $messages")
    val lines =
            listOf("${expected.size} better max level books in ${expected.last().first} rerolls:") +
                    expected.map { (count, book) ->
                      val note =
                              if (book.enchantment != dear.enchantment) "nobody nearby sells it"
                              else "replaces the one @ ${dear.cost} at $at"
                      "$count: ${book.describe().string} ($note)"
                    }
    helper.assertValueEqual(messages.first().lines(), lines, "list")
    val (start, names) = messages.last().split(": ")
    helper.assertValueEqual(start, "None better in the next 10000 rerolls", "what's left")
    val name = cheapest.enchantment.value().description().string
    helper.assertTrue(name in names.split(", "), "$name got better: $names")
    helper.assertValueEqual(result, 0, "result")
    villagers.forEach { it.discard() }
    helper.succeed()
  }

  @GameTest
  fun skipsToBooks(helper: GameTestHelper) {
    val plains = type(helper, VillagerType.PLAINS)
    val messages = mutableListOf<String>()
    fun check(search: String, skip: String) {
      messages.clear()
      val rerolls = run(helper, search, messages)
      val found = messages.single()
      helper.assertTrue(rerolls > 0, "$search found nothing: $found")
      val expected = predict(helper, plains, rerolls + 20).drop(rerolls - 1)

      messages.clear()
      helper.assertValueEqual(run(helper, skip, messages), rerolls, "result of $skip")
      println("nextbook-test skip: $skip: $messages")
      val unit = if (rerolls == 2) "reroll" else "rerolls"
      val book = found.replace(Regex(", in \\d+ rerolls?"), "")
      helper.assertValueEqual(
              messages.single(),
              "Skipped ${rerolls - 1} $unit, next is $book",
              "message of $skip"
      )
      helper.assertValueEqual(predict(helper, plains, 21), expected, "trades after $skip")

      // It's next now, so there's nothing left to skip
      helper.assertValueEqual(run(helper, skip, messages), 1, "result of a second $skip")
      helper.assertValueEqual(predict(helper, plains, 21), expected, "trades after a second $skip")
      val actual = describe(createLibrarian(helper, plains))
      helper.assertValueEqual(actual, expected.first(), "librarian after $skip")
    }
    // With nobody selling books nearby, the next missing one is also the next better one
    check("nextbook", "nextbook skip all")
    check("nextbook", "nextbook skip")
    check("nextbook", "nextbook skip all better")
    check("nextbook smite", "nextbook skip smite")
    check("nextbook smite better", "nextbook skip smite better")

    // A dearer one nearby can be bettered, but isn't missing
    val pos = helper.absoluteVec(Vec3.atCenterOf(SPAWN))
    val book =
            TradePredictor.librarians(helper.level, pos, plains)!!
                    .flatMap { Books.of(it) }
                    .first { it.isMaxLevel && !it.enchantment.`is`(EnchantmentTags.CURSE) }
    val seller = sell(helper, book.copy(cost = book.cost + 1))
    messages.clear()
    val better = run(helper, "nextbook", messages)
    val missing = run(helper, "nextbook skip all", messages)
    helper.assertTrue(missing > better, "skip all didn't pass a book that's sold: $messages")
    seller.discard()

    // Never sold by villagers
    val before = predict(helper, plains)
    helper.assertValueEqual(run(helper, "nextbook skip swift_sneak", messages), 0, "no such book")
    helper.assertValueEqual(predict(helper, plains), before, "trades after finding nothing")
    helper.succeed()
  }

  @GameTest
  fun doesNotRollNearbyVillagers(helper: GameTestHelper) {
    val plains = type(helper, VillagerType.PLAINS)
    val villager = helper.spawn(EntityTypes.VILLAGER, SPAWN)
    villager.villagerData =
            villager.villagerData
                    .withType(plains)
                    .withProfession(helper.level.registryAccess(), VillagerProfession.LIBRARIAN)
    val before = predict(helper, plains)
    run(helper, "nextbook", mutableListOf())
    val offers: MerchantOffers? = villager.offers
    helper.assertTrue(offers == null, "the command rolled a villager's trades")
    helper.assertValueEqual(predict(helper, plains), before, "prediction after the command")
    villager.discard()
    helper.succeed()
  }

  @GameTest
  fun commandGivesUp(helper: GameTestHelper) {
    val messages = mutableListOf<String>()
    // Never sold by villagers
    helper.assertValueEqual(run(helper, "nextbook swift_sneak", messages), 0, "command result")
    helper.assertValueEqual(
            messages.toList(),
            listOf("No Swift Sneak in the next 1000 rerolls"),
            "messages"
    )
    helper.succeed()
  }

  @GameTest
  fun commandIsForOperators(helper: GameTestHelper) {
    fun allowed(permissions: LevelBasedPermissionSet): Boolean {
      val messages = mutableListOf<String>()
      run(helper, "nextbook swift_sneak", messages, permissions)
      return messages.first().startsWith("No Swift Sneak")
    }
    helper.assertTrue(!allowed(LevelBasedPermissionSet.ALL), "everyone can use it")
    helper.assertTrue(!allowed(LevelBasedPermissionSet.MODERATOR), "moderators can use it")
    helper.assertTrue(allowed(LevelBasedPermissionSet.GAMEMASTER), "operators can't use it")
    helper.succeed()
  }

  /** Runs a command beside a plains villager, adds its output to [messages] and returns its result. */
  private fun run(
          helper: GameTestHelper,
          command: String,
          messages: MutableList<String>,
          permissions: LevelBasedPermissionSet = LevelBasedPermissionSet.GAMEMASTER
  ): Int {
    val output =
            object : CommandSource {
              override fun sendSystemMessage(message: Component) {
                messages += message.string
              }
              override fun acceptsSuccess() = true
              override fun acceptsFailure() = true
              override fun shouldInformAdmins() = false
            }
    val server = helper.level.server
    val villager = helper.spawn(EntityTypes.VILLAGER, SPAWN)
    villager.villagerData = villager.villagerData.withType(type(helper, VillagerType.PLAINS))
    var result = 0
    val source =
            server.createCommandSourceStack(helper.level)
                    .withSource(output)
                    .withPosition(villager.position())
                    .withPermission(permissions)
                    .withCallback { _, value -> result = value }
    server.commands.performPrefixedCommand(source, command)
    villager.discard()
    return result
  }

  /** Adds a villager that sells [book]. */
  private fun sell(helper: GameTestHelper, book: Book): Villager {
    val villager = helper.spawn(EntityTypes.VILLAGER, SPAWN)
    val item = EnchantmentHelper.createBook(EnchantmentInstance(book.enchantment, book.level))
    villager.offers =
            MerchantOffers().apply {
              add(MerchantOffer(ItemCost(Items.EMERALD, book.cost), item, 12, 1, 0.2f))
            }
    return villager
  }

  private fun type(helper: GameTestHelper, key: ResourceKey<VillagerType>): Holder<VillagerType> =
          helper.level.registryAccess().lookupOrThrow(Registries.VILLAGER_TYPE).getOrThrow(key)

  private fun smiteLevel(offer: MerchantOffer): Int =
          EnchantmentHelper.getEnchantmentsForCrafting(offer.result)
                  .entrySet()
                  .firstOrNull { it.key.`is`(Enchantments.SMITE) }
                  ?.intValue ?: 0

  private fun predict(
          helper: GameTestHelper,
          type: Holder<VillagerType>,
          count: Int = 20
  ): List<String> {
    val pos = helper.absoluteVec(Vec3.atCenterOf(SPAWN))
    return TradePredictor.librarians(helper.level, pos, type)!!.take(count).map(::describe).toList()
  }

  /** Makes a librarian and opens its trades, like a player would. */
  private fun createLibrarian(helper: GameTestHelper, type: Holder<VillagerType>): MerchantOffers {
    val villager = helper.spawn(EntityTypes.VILLAGER, SPAWN)
    val registries = helper.level.registryAccess()
    villager.villagerData =
            villager.villagerData.withType(type).withProfession(registries, VillagerProfession.LIBRARIAN)
    return villager.getOffers().also { villager.discard() }
  }

  /** Everything about the trades that was rolled, in a form that can be compared. */
  private fun describe(offers: MerchantOffers): String =
          offers.joinToString { offer ->
            val enchantments =
                    EnchantmentHelper.getEnchantmentsForCrafting(offer.result).entrySet().map {
                      "${it.key.unwrapKey().get().identifier().path} ${it.intValue}"
                    }
            "${offer.baseCostA} + ${offer.costB} -> ${offer.result} $enchantments x${offer.maxUses}"
          }

  private companion object {
    val REBALANCE = java.lang.Boolean.getBoolean("nextbook.test.rebalance")
    val SPAWN = BlockPos(2, 1, 2)
  }
}
