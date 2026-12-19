# irontrades

Sells iron to one villager after another without leaving the trading screen. When
you sell a villager all the iron it buys, the screen changes to the nearest
villager in reach that still buys iron, with the iron trade selected and your iron
in place. Keep shift clicking the emeralds until you're out of iron.

It's off by default. An operator can turn it on and off without a restart, and the
server remembers it in `config/mono.properties`:

```
/irontrades on
/irontrades off
```

`/irontrades` tells whether it's on.

It works with every villager that buys iron: armorers, toolsmiths and
weaponsmiths. They're normal trades, so prices, stock and experience don't change.

The screen stays where it is if:

- you don't have enough iron left for another trade
- nobody else in reach buys iron. Reach is how far you can click on a villager,
  though walls don't matter. Villagers that are asleep or trading with someone
  else don't count.
- the villager was already sold out when you opened it, so you can still use its
  other trades
