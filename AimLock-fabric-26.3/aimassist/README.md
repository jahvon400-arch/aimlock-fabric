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
- Settings are saved to `config/aimlock.json`.

## Player radar
- Press **U** to show the radar for a few seconds. Press **U** again to hide it early.
- The radar is a square in the top-right corner. You are the green dot in the middle, and the top of the square is the way you are facing. Other players are yellow dots, and the nearest one is a bigger red dot. Players beyond the range are pinned to the edge so you still see their direction.
- A big red arrow around your crosshair points toward the nearest player, with their name and distance.
- Press **O** to turn the whole radar feature on or off. The same switch is in Mod Menu.
- In Mod Menu (Aim Lock > Configure, right column): **Show Time** (0 to 60 seconds; 0 means it stays up until you press U again), **Radar Size**, **Range** (16 to 128 blocks) and **Arrow Size**.
- Both keys can be rebound in Options > Controls > Key Binds > Aim Lock.
- Settings in `config/aimlock.json`: `radarEnabled`, `radarSeconds`, `radarSize`, `radarRange`, `arrowSize`.

## Auto Water
- **Stuck in a cobweb:** if you have a water bucket in your hotbar (or off hand), water is placed on top of the web. It flows down and washes the web away. It only fires when a valid spot exists, so it does nothing if there is no room for water.
- **On fire:** water is placed at your feet.
- Your view does not visibly move. It aims at the right block for one click and goes straight back.
- It picks the bucket from your hotbar and puts your selected slot back afterwards. It does not run in the Nether (water evaporates there) or while a menu is open.
- **Reaction speed** (Mod Menu, right column): from Instant to 1000 ms. The web or fire has to last that long before it reacts. After a placement it waits 1 second before it can act again.
- Separate switches for **Cobwebs** and **On Fire**, and the **H** key (or the Mod Menu button) turns the whole feature on or off.
- The water stays where it is placed. Pick it up yourself with the bucket afterwards.
- Settings in `config/aimlock.json`: `waterEnabled`, `waterWebs`, `waterFire`, `waterDelayTicks`.

## Build
Requires JDK 25.

    ./gradlew build

The jar is in `build/libs/aimlock-1.0.0.jar`. Put it in your `mods` folder with Fabric Loader, Fabric API and Mod Menu for 26.3.

If the Gradle wrapper is missing, generate it with `gradle wrapper --gradle-version 9.7.1` (or copy `gradlew`, `gradlew.bat` and the `gradle/` folder from the Fabric example mod).

## Verify before building
Versions in `gradle.properties` came from Fabric's docs and release pages. Check them at https://fabricmc.net/develop. In particular `loader_version` and `loom_version`.

## Heads up
Aim assist, a player radar and automatic water placement are cheats on almost every public PvP server and will get you banned. Use them in singleplayer, on your own server, or where the staff have allowed it.
