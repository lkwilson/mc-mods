# mc-mods

mono, an experimental Minecraft mod with lots of small, unrelated features for my
own servers. It's a Fabric mod for a single Minecraft version, 26.4, and only the
server needs it.

- [irontrades](docs/irontrades.md): goes on to the next villager when one has bought all the iron it wants (off by default)
- [nextbook](docs/nextbook.md): tells how many librarian rerolls away a book is, or the next one worth keeping

# Install

The newest release is always at the same URL:

```
https://github.com/lkwilson/mc-mods/releases/latest/download/mono.jar
```

It needs Fabric API and Fabric Language Kotlin.

# Development

Needs a Java 25 JDK, such as from `nix develop`.

```
# Build the mod and run the in-game tests
./gradlew build

# Run a server with the mod
./gradlew runServer
```

The jar ends up in `build/libs/`.

To add a feature, give it a package in `src/main/kotlin/lkwilson/mono/` and
register it in `Mono.kt`. Its in-game tests go in `src/gametest/`, listed in the
`fabric.mod.json` there.

# Release

Change `mod_version` in `gradle.properties`. Once that's on `main`, CI tags it as
`v<mod_version>` and releases the jar.
