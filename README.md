# mc-mods

Experimental Minecraft mods for my own servers. They're Fabric mods for a single
Minecraft version, 26.4, and only the server needs them.

- [nextbook](mods/nextbook): tells how many librarian rerolls away a book is

# Install

Every push to `main` replaces the jars on the `latest` release, so each mod's URL
stays the same:

```
https://github.com/lkwilson/mc-mods/releases/download/latest/<mod>.jar
```

They need Fabric API and Fabric Language Kotlin. The version a server logs at
startup ends in the commit that its jar was built from.

# Development

Needs a Java 25 JDK, such as from `nix develop`.

```
# Build every mod and run the in-game tests
./gradlew build

# Run a server with one mod
./gradlew :nextbook:runServer
```

The jars end up in `mods/<mod>/build/libs/`.

The root `build.gradle` is the build for every mod. The Minecraft version and the
other versions are in `gradle.properties`.

To add a mod, create `mods/<mod>/src/main/resources/fabric.mod.json` and it's
picked up by itself. These are optional:

- `src/gametest/`: in-game tests, with a `fabric.mod.json` whose id is `<mod>-test`
- `src/main/resources/<mod>.accesswidener`: access to Minecraft's private code
- `build.gradle`: anything else that only this mod needs
