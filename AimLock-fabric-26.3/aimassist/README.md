# Aim Lock (Fabric, Minecraft 26.3, client only)

Hit a player once and your view locks onto that one player.

## How it works
- The toggle key (default **V**) turns the mod on and off. Toggling also clears the current lock.
- With the mod on, the **first player you hit** becomes your target.
- Your view is pulled toward that player every tick. Hitting anyone else does not change the target.
- **Flick away to break free:** turn your mouse sharply away from the target and the lock is released, so you can retreat and heal. Hits are ignored for about 1.5 seconds afterward so a stray swing can't re-lock you. Your next hit after that locks on again.
- The lock also clears on its own if the target dies, leaves, or gets farther than the release distance (default 24 blocks).
- **Strength** is set in Mod Menu (Aim Lock > Configure), from 1% (mild) to 100% (full lock-on, always looking at them).
- **Flick-Away Release** is also in Mod Menu, from 10 to 120 degrees per tick. Lower means it's easier to break free (default 35).
- Rebind the toggle key in Options > Controls > Key Binds > Aim Lock. Mouse side buttons work too. If you used an earlier version, your old key (Y) is remembered, so rebind it once there.
- Settings are saved to `config/aimlock.json` (`strength`, `breakAwayDegrees`, `enabled`, `releaseDistance`).

## Build
Requires JDK 25.

    ./gradlew build

The jar is in `build/libs/aimlock-1.0.0.jar`. Put it in your `mods` folder with Fabric Loader, Fabric API and Mod Menu for 26.3.

If the Gradle wrapper is missing, generate it with `gradle wrapper --gradle-version 9.7.1` (or copy `gradlew`, `gradlew.bat` and the `gradle/` folder from the Fabric example mod).

## Verify before building
Versions in `gradle.properties` came from Fabric's docs and release pages. Check them at https://fabricmc.net/develop. In particular `loader_version` and `loom_version`.

## Heads up
Aim assist is a cheat on almost every public PvP server and will get you banned. Use it in singleplayer, on your own server, or where the staff have allowed it.
