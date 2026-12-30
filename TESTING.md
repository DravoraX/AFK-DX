# AFKDX 1.2.0 verification

## Automated tests

The 18 JUnit cases cover timers, region selection, rank resolution, configuration loading and safe edits. The new cases check multiple command expansion and order, simple and ranked profiles, display overrides, stable command IDs, legacy area names, invalid commands and duplicate profiles. Run `gradlew.bat test` or `./gradlew test`.

The suite passed with Spigot API 1.21.11-R0.2 and 26.1, 26.1.1, 26.1.2, 26.2 and 26.3 R0.1 snapshots. The distributable JAR is built against 1.21.11. Class file version 65 targets Java 21. The Folia-only adapter is exercised on real servers separately.

## Version 1.2.0 gameplay checks

Paper 26.3 build 278 on Java 25 generated all default files, loaded both example profiles and completed a reload on a fresh install.

Spigot 1.21.11 build 4598 on Java 21 and Folia 26.3 build 31 on Java 25 passed the following flow. The Folia client used ViaVersion and ViaBackwards 5.13.2. The tests kept the existing 1.1.0 messages, display, teleport and reward files.

1. Add a simple profile to `config.yml` with two commands, `experience add {player} 7 points` and `give {player} emerald 2`. Set the interval to eight seconds on a test area with the legacy `name` key.
2. Preview from outside the zone. Verify both commands show the current player name and neither runs.
3. Set the display name to Cloud Garden and the reward color to purple. Verify `/afk list`, travel and the custom boss bar use the new name.
4. Rename the zone to Moon Garden mid-cycle and reload. Check that the same countdown continues and the new text is visible. Preview again using the book in the admin menu.
5. Verify one cycle grants exactly seven XP and two emeralds. The test uses built-in commands. Actual economy and points commands depend on the server's installed plugins.

## Previous 1.1.0 runtime checks

| Server | JVM | Checks |
| --- | --- | --- |
| Folia 1.21.11 build 14 | 25 | Player flow, concurrent cross-region teleports, rank rewards, reload and disconnect |
| Folia 26.1.2 build 8 | 25 | Start, list, reload and stop |
| Folia 26.2 build 7 | 25 | Start, list, reload and stop |
| Folia 26.3 build 31 | 25 | Standalone startup and reload, then area setup, GUI, cancellation, cross-region travel, items and XP with a translated client |
| Paper 1.21.11 build 132 | 25 | Player flow, LuckPerms 5.5.87, full inventory and movement cancellation |
| Spigot build 4598, CraftBukkit 1.21.11 | 21 | Player flow with the default member tier |
| Spigot 26.1.2 build 4632 | 25 | Start, list, reload and stop |
| Spigot 26.2 build 4648 | 25 | Start, list, reload and stop |
| Paper 26.3 build 278 | 25 | Start, list, reload and stop |

All nine server installations used the same AFKDX JAR. The servers were bound to localhost. The 26.3 Folia gameplay run used ViaVersion and ViaBackwards 5.13.2 to connect an automated 1.21.11 client. AFKDX does not require those plugins. No standalone CraftBukkit distribution distinct from the Spigot builds was tested. The automated client checked inventory windows, messages, title and boss bar events, positions, XP and items. Visual appearance on a specific resource pack and prolonged production load remain untested.

## Concurrent Folia check

Two automated players occupied separate zones around (8, 64, 8) and (1024, 64, 1024) on Folia 1.21.11 with three tick threads. The first had the LuckPerms MVP node and the other used the fallback. Both reward intervals were four seconds.

1. Verify the first player receives a diamond and 20 XP in meadow. Verify the second earns 15 XP in starlight.
2. Start five-second trips in opposite directions and run a console reload while both are pending. Verify both players arrive at the opposite spawns.
3. Check that the MVP now receives two emeralds and 40 XP and the member earns two iron ingots.
4. Start return trips, disconnect the second player during the countdown and reload again. The first player's return should still complete.

## Repeating the player flow on a test server

1. With normal player permissions plus admin access, select two corners on a flat platform. Use `/afkdx create lake meadow`, `/afkdx interval lake 3` and `/afkdx setspawn lake`.
2. Open `/afkdx`, select the star and check the reward chest. Check `/afk status` and wait for a two-iron-ingot reward.
3. Move out. Check that the bar disappears. Start `/afk`, then `/afk cancel`. Start again and wait five seconds. Verify the saved position and a new reward bar.
4. Change the profile with `/afkdx profile lake starlight`. A member should receive 15 XP. Reload and check the area is still present.
5. With LuckPerms installed, assign a test group both example rank permissions. In meadow, fill all storage slots with stone. Check that no diamond or XP is awarded until there is space for the diamond. Free space and check that the next retry delivers one diamond and 20 XP. Walking during travel should cancel it.
6. Use `/afkdx remove lake confirm` on the disposable area. Disconnect and shut down the test server.
