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
Auto Water is an assist: it sets everything up, **you do the clicks**. When you are stuck in a cobweb or on fire and have a water bucket:

1. It pulls out the water bucket (hotbar or off hand).
2. It turns your view smoothly to the right spot and holds it there. **Aim Lock is paused** for the whole sequence.
3. **You right-click** to place the water: on top of the web, or at your feet when you are on fire. It only sets up when a valid spot exists.
4. It waits for the web to wash away or the fire to go out.
5. It turns your view to the water and holds it there.
6. **You right-click** to pick the water back up.
7. It turns your view back to where you were looking, puts your hotbar slot back, and Aim Lock takes over again.

- If you do not click within about 5 seconds, it gives up and gives you your view back (the water stays where it is).
- **To cancel at any time:** scroll to another hotbar slot (or press a number key), or press **H**. You get control straight back.
- **Reaction** (Mod Menu, right column): from Instant to 1000 ms. The web or fire has to last that long before it reacts. After a sequence it waits 1 second before it can run again.
- **Turn Speed**: 10% (slow and smooth) to Instant. The turn eases out as it gets close to the target.
- **Look at Water** turns step 5 on or off. When off, it turns you back after the web is gone and you pick the water up yourself.
- Separate switches for **Cobwebs** and **On Fire**. The **H** key (or the Mod Menu button) turns the whole feature on or off.
- It does not run in the Nether (water evaporates there) or while a menu is open. If you die or open a menu mid-sequence it stops and gives your hotbar back.
- Settings in `config/aimlock.json`: `waterEnabled`, `waterWebs`, `waterFire`, `waterDelayTicks`, `waterTurnSpeed`, `waterPickup`.

## Ore tracer
- Press **K** to turn the tracer on or off, and **J** to switch which ore it looks for (diamond, ancient debris, emerald, gold, iron). The same settings are in Mod Menu (left column, under the aim assist rows).
- It scans the chunks your game has loaded, finds the nearest block of that ore, and shows an arrow at the bottom of the screen that points to it (up = straight ahead), with the distance, the coordinates, and how far up or down it is.
- **Ore Range** is how many chunks around you it scans (2 to 8, default 5). It can only see chunks your game has loaded, so it cannot find ores in the whole world, only the ones near you.
- It only reads blocks your game has actually received from the server. It does not see through anything and does not try to get around server protection. On a server with anti-X-ray it shows exactly what the server sent: hidden ores are simply not there, and some anti-X-ray setups send fake ores, which it will point at too.
- Off by default. Settings in `config/aimlock.json`: `oreEnabled`, `oreType`, `oreRangeChunks`.

## Build
Requires JDK 25.

    ./gradlew build

The jar is in `build/libs/aimlock-1.0.0.jar`. Put it in your `mods` folder with Fabric Loader, Fabric API and Mod Menu for 26.3.

If the Gradle wrapper is missing, generate it with `gradle wrapper --gradle-version 9.7.1` (or copy `gradlew`, `gradlew.bat` and the `gradle/` folder from the Fabric example mod).

## Verify before building
Versions in `gradle.properties` came from Fabric's docs and release pages. Check them at https://fabricmc.net/develop. In particular `loader_version` and `loom_version`.

## Heads up
Aim assist, a player radar, automatic water placement and an ore tracer are cheats on almost every public PvP server and will get you banned. Use them in singleplayer, on your own server, or where the staff have allowed it.
