# nextbook

Tells how many rerolls it takes for a librarian to sell an enchanted book:

```
/nextbook mending
Mending 1/1 @ 12, in 14 rerolls
```

That's the level, max level and emerald cost of the next Mending book, whatever
its level. The 14th librarian to roll its first trades from now will sell it. It
looks 1000 rerolls ahead and says so if there's no such book.

Only operators can use it, unless a permissions mod grants `nextbook:command`.

# What counts as a reroll

All librarians on the server share one sequence of first trades, and the command
only looks ahead in it. So the count goes down whenever any librarian rolls its
first trades, including other players' librarians and ones that roll no book.

A librarian rolls when something first asks for its trades, not when it takes the
job. That's a player opening them, or the librarian checking whether to restock
while it works at its lectern. Breaking the lectern before either doesn't use up
a reroll.

# Datapacks

The prediction runs Minecraft's own trade code, so it follows datapacks that
change the trades. With some, such as `trade_rebalance`, the books depend on the
villager's type. The command then assumes that every reroll is of the same type as
the villager nearest to you, or of the local biome's type if none is within 16
blocks.
