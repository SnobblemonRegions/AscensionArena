# AscensionArena

The Arena, gyms of your own and Signature Moves, for Cobblemon servers on Minecraft 1.21.1 (Fabric). It plugs into [AscensionLib](https://github.com/SnobblemonRegions/AscensionLib), which it needs on the same server. Server-side only.

## Building

The build compiles against AscensionLib from a `maven` folder beside this checkout. Clone both next to each other, then:

```
cd AscensionLib
gradlew publishLibrary        # again after every change to AscensionLib
cd ../AscensionArena
gradlew build                 # tests and the jar, build/libs/AscensionArena-<version>.jar
gradlew runServer             # a development server with AscensionLib and this mod
```

`gradle.properties` says which AscensionLib version it uses. JDK 21 is needed.

## Where things are

The Arena's world keeps the name `ascensionlib:arena`, so existing worlds stay valid.

- [`docs/SIGNATURE-MOVES.md`](docs/SIGNATURE-MOVES.md): Signature Moves and their scripts
- [`docs/gym-league/`](docs/gym-league/): The Arena and the Gym League

What players and server owners notice is in AscensionLib's changelog. Player data, the wallet, the rules and the item art belong to AscensionLib; this mod reaches it through `com.ascensionlib.feature` and never
names a class of the other feature mods.

MIT, see [`LICENSE`](LICENSE).
