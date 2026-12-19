# nextbook

Tells how many rerolls it takes for a librarian to sell an enchanted book:

```
/nextbook mending
Mending 1/1 @ 12, in 14 rerolls
```

That's the level, max level and emerald cost of the next Mending book, whatever
its level. The 14th librarian to roll its first trades from now will sell it. It
looks 1000 rerolls ahead and says so if there's no such book.

# Finding a better book

Without an enchantment, it finds the next book worth keeping a villager for: one
at its max level that no villager nearby sells, or not as cheaply.

```
/nextbook
Mending 1/1 @ 12, in 14 rerolls (replaces the one @ 20 at 10, 64, -5)

/nextbook
Unbreaking 3/3 @ 24, in 3 rerolls (nobody nearby sells it)
```

So reroll that many times, keep the new villager, and get rid of the one at those
coordinates. `/nextbook mending better` does the same for one enchantment.

# Getting every book

`/nextbook all` tells how many rerolls it takes to see every max level book that
no villager nearby sells yet, and which rerolls to keep:

```
/nextbook all
3 missing max level books in 412 rerolls:
3: Unbreaking 3/3 @ 24
14: Mending 1/1 @ 12
412: Sharpness 5/5 @ 48
```

It lists the first of each, not the cheapest, and leaves out curses. The numbers
count from now, so run it again after keeping one. It looks 10000 rerolls ahead and
names the books that don't come by then. With `trade_rebalance` that's most of
them, since each villager type only sells some.

`/nextbook all better` also lists the books you have but could get cheaper, and
which villager each one replaces:

```
/nextbook all better
2 better max level books in 14 rerolls:
3: Unbreaking 3/3 @ 24 (nobody nearby sells it)
14: Mending 1/1 @ 12 (replaces the one @ 20 at 10, 64, -5)
```

It names the books that don't get any better, such as those already at their lowest
cost.

# Skipping to a book

`skip` uses up the rerolls before a book, so that the next librarian to roll its
first trades sells it:

```
/nextbook skip mending
Skipped 13 rerolls, next is Mending 1/1 @ 12
```

- `/nextbook skip`, or `skip all better`: the next better book, as found by
  `/nextbook`
- `/nextbook skip all`: the next book on the list of `/nextbook all`
- `/nextbook skip mending`: the next Mending, at any level and cost
- `/nextbook skip mending better`: as found by `/nextbook mending better`

This can't be undone, and it's for the whole server: the skipped books are gone for
every player. Any librarian can be the next to roll, so have yours ready. If the
book is next already, it skips nothing.

# What counts as nearby

`/nextbook`, `better` and `all` compare with every villager within 64 blocks of
you, in loaded chunks, whose trades have been rolled. Costs are the emeralds
before discounts and demand. Curses only count if you ask for one by name.

# Permissions

Only operators can use it, unless a permissions mod grants `nextbook:command`.

# What counts as a reroll

All librarians on the server share one sequence of first trades. Except for `skip`,
the command only looks ahead in it. So the count goes down whenever any librarian rolls its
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
