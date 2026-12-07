# Aim Lock (Fabric, Minecraft 26.3, client only)

Hit a player once and your view locks onto that one player.

## How it works
- **Y** toggles the mod on and off. Toggling also clears the current lock.
- With the mod on, the **first player you hit** becomes your target.
- Your view is pulled toward that player every tick. Hitting anyone else does not change the target.
- The lock clears on its own if the target dies, leaves, or gets farther than the release distance (default 24 blocks). Your next hit locks a new target.
- **Strength** is set in Mod Menu (Aim Lock > Configure), from 1% (mild) to 100% (full lock-on, always looking at them).
- You can rebind Y in Options > Controls > Key Binds > Aim Lock.
- Settings are saved to `config/aimlock.json` (`strength`, `enabled`, `releaseDistance`).

## Build
Requires JDK 25.

    ./gradlew build

The jar is in `build/libs/aimlock-1.0.0.jar`. Put it in your `mods` folder with Fabric Loader, Fabric API and Mod Menu for 26.3.

If the Gradle wrapper is missing, generate it with `gradle wrapper --gradle-version 9.7.1` (or copy `gradlew`, `gradlew.bat` and the `gradle/` folder from the Fabric example mod).

## Verify before building
Versions in `gradle.properties` came from Fabric's docs and release pages. Check them at https://fabricmc.net/develop. In particular `loader_version` and `loom_version`.

## Heads up
Aim assist is a cheat on almost every public PvP server and will get you banned. Use it in singleplayer, on your own server, or where the staff have allowed it.
