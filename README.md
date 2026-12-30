# AFKDX · 1.2.0

**Paper, Folia, Spigot and Bukkit API • Minecraft 1.21.11 through 26.3**

AFKDX rewards a continuous stay inside a selected cuboid. It works for players who walk in or use `/afk`. Players may move within their zone. The timer measures time in the zone and does not check for keyboard inactivity.

## First area in two minutes

1. Build with the included Gradle wrapper or use the compiled **AFKDX-1.2.0.jar**. Stop the server, replace any earlier AFKDX JAR in `plugins`, and start the server. Keep your existing `plugins/AFKDX/` settings. Install LuckPerms if you want group-based permissions. AFKDX requires no other plugin.
2. As an operator, use `/afkdx wand`. Left-click and right-click opposite **floor** corners. The wand selects the block above each clicked block. For exact 3D bounds, stand at opposite corners and run `/afkdx pos1` and `/afkdx pos2`. Include every block height where players' feet can be, including raised seats or jumping space if desired.
3. Run `/afkdx create garden meadow`. The first area is the default. Walk-in rewards begin immediately.
4. Stand on a full, safe block **inside** the area, face the desired direction and run `/afkdx setspawn garden`. The location and view are saved. An area without a spawn stays walk-in only.
5. Walk outside, run `/afk` and stay still for five seconds. Use `/afk status` to see the upcoming reward. The default interval is five minutes.
6. For a quick trial, use `/afkdx interval garden 10`. Return to the shared interval with `/afkdx interval garden 0` after testing.

Prefer a menu? Open **/afkdx**. The rod gives a wand. The green dye creates a numbered area from your selection. Click an area to set its spawn, cycle reward profiles, adjust timing, resize it, make it the default, test travel or remove it. Delete has a separate confirmation screen. The star marks the default. A profile's chest shows each tier's reward.

## Give money and points together

Add this block at the top level of `plugins/AFKDX/config.yml`. You can paste it into an existing 1.1.0 file. Replace the example commands with the commands your economy and points plugins accept from console.

```yaml
rewards:
  payday:
    summary: "&#78F5CC$100 &7+ &#C5B8FF5 points"
    commands:
      - "eco give {player} 100"
      - "points give {player} 5"
```

1. Run `/afkdx reload` to validate the file.
2. Run `/afkdx profile garden payday` to assign the bundle to garden.
3. Run `/afkdx preview garden` to see the boss bar text, items and expanded commands in chat. Preview uses your name and gives nothing. To inspect a specific rank, use `/afkdx preview garden vip` on an area with a VIP tier.

Each dash adds another console command to the **same payout**. The server runs them in order. A leading slash is optional. The summary tells players what to expect. Update it whenever you change the commands. Preview shows the text sent to console, so only grant admin access to trusted staff. Test your external commands on a test account before enabling payouts.

To add items, place `items: {EMERALD: 2}` beside `commands` and update the summary. For separate payouts by rank, use the tiered example below. The same profile formats work under `rewards` in config.yml and `profiles` in modules/rewards.yml. Give each profile a unique ID across both files. An area selects a single profile.

## Change the name and boss bar

Run `/afkdx rename garden &#78F5CC&lCloud Garden` and `/afkdx color garden purple`. Players see **Cloud Garden** and can still travel with `/afk garden`. Use `/afkdx color garden default` to inherit the global color again. In `/afkdx edit garden`, the name tag shows the command, the ink sac cycles colors and the book previews your reward.

For a custom layout, merge these lines into your existing area in `modules/areas.yml`. Keep its world, corners and spawn. Run `/afkdx reload` after editing.

```yaml
areas:
  garden:
    display-name: "&#78F5CC&lCloud Garden"
    display:
      reward-color: PURPLE
      travel-color: BLUE
      style: SOLID
      reward-bar: "{area} &8◆ &f{time} &8• &r{reward}"
      travel-bar: "&fNext stop &8› &r{area} &8• &f{seconds}s"
      enter: "&fWelcome to {area} &8• &r{reward} &7every {interval}"
      reward: "&#78F5CC+ &r{reward} &8• &r{area}"
```

Missing settings inherit from `modules/display.yml` and `messages.yml`. Set `boss-bar: false` in an area's display section to hide both bars. You can also override `status`, `list-entry`, `leave`, `full-bar`, `full`, `partial`, `reminder`, `travel-start`, `travel-title`, `travel-subtitle` and `arrived`. Empty chat templates are muted. Legacy `name` values still work. An explicit `display-name` takes precedence.

| Display token | Value |
| --- | --- |
| `{area}`, `{id}` | Styled area name and stable area ID |
| `{tier}`, `{tier_id}` | Tier display name and stable tier ID |
| `{profile}`, `{reward}` | Profile name and selected reward summary |
| `{time}`, `{seconds}`, `{interval}` | Time remaining, seconds remaining and total reward interval |
| `{player}` | Player name |

**Console commands** use `{player}`, `{uuid}`, `{area}` and `{tier}`. The last two always use stable IDs, so changing a styled name cannot change a command.

## A second area

Select another pair of corners, then use the following commands while standing inside the new region.

```text
/afkdx create observatory starlight
/afkdx setspawn observatory
/afkdx interval observatory 3600
```

Players can now use `/afk observatory` for hourly rewards or `/afk garden` for the shared interval. To restrict the observatory to a group, set its `permission` in `modules/areas.yml` to `afkdx.area.lounge`, grant that permission to the group and run `/afkdx reload`. An area permission controls rewards and AFKDX travel. Use a protection plugin to block physical entry or combat.

## LuckPerms

AFKDX uses the server's effective permission check. Existing LuckPerms groups can have **any names**. Substitute your actual group names for `vip` and `mvp`.

```text
/lp group vip permission set afkdx.rank.vip true
/lp group mvp permission set afkdx.rank.mvp true
/lp group mvp permission set afkdx.area.lounge true
```

The highest priority matching tier wins once per payout, even with inherited permissions. Everyone else gets the profile's lowest priority tier with an empty permission. Rank changes apply at payout. The rank has no effect on time.

| Example profile | Member | VIP | MVP |
| --- | --- | --- | --- |
| meadow | 2 iron ingots | 3 gold ingots + 10 XP | 1 diamond + 20 XP |
| starlight | 15 XP | 4 amethyst shards + 25 XP | 2 emeralds + 40 XP |

The example rank and lounge nodes default to false, including for operators. For custom nodes, check your permission plugin's operator and wildcard behavior.

## Configuration

Files are generated under `plugins/AFKDX/`. Edit UTF-8 YAML with spaces and run **/afkdx reload**. Invalid edits rejected during reload leave the current settings active. The plugin refuses to overwrite an area file edited outside the game until you reload it. Back up your configuration before bulk edits.

| File | Purpose |
| --- | --- |
| `config.yml` | Default interval, console banner, spectator eligibility, payout logs and optional reward profiles |
| `modules/areas.yml` | World, inclusive corners, priority, profile, spawn, access permission, optional interval and default destination |
| `modules/rewards.yml` | Reusable profiles, ranked item bundles and console commands |
| `modules/teleport.yml` | Travel switch, 0–300 second delay, movement threshold, damage cancellation and destination checks |
| `modules/display.yml` | Two boss bar colors, bar style, titles, sounds, chat reminders and entry notices |
| `messages.yml` | Player text, small caps and colors using `&#RRGGBB` or standard `&` codes |

### Rank-specific rewards

Add this example as another child of `profiles:` in `modules/rewards.yml`. Use material names supported by your server. Only trusted administrators should edit reward files, as commands run with console privileges.

```yaml
  treasury:
    name: "Treasury"
    tiers:
      member:
        permission: ""
        priority: 0
        items: {COPPER_INGOT: 4}
      patron:
        display-name: "&#C5B8FFPatron"
        permission: afkdx.rank.patron
        priority: 10
        items: {EMERALD: 3, GOLD_INGOT: 2}
        commands:
          - "experience add {player} 25 points"
          - "points give {player} 5"
        summary: "3 emeralds + 2 gold ingots + 25 XP + 5 points"
```

After reloading, use `/afkdx profile garden treasury`. Grant `afkdx.rank.patron` to the appropriate group. Command tokens are `{player}`, `{uuid}`, `{area}` (ID) and `{tier}` (ID). Use a custom item or economy plugin's console command to grant keys, coins or custom items. Keep optional `summary` text in sync with the actual bundle. Each tier needs items, commands or both. Each profile needs a single fallback with the lowest priority and unique priority values.

### Timing and delivery

- Only one zone can pay at a time. The highest area priority wins, then the alphabetically first ID. If that area is locked, the player earns nothing there. A spawn that belongs to a different winning zone is rejected.
- Time starts on detection, normally within one second. Exiting, dying, losing eligibility, disconnecting or stopping the server clears progress. Cosmetic edits to names, messages, bars and summaries preserve progress. Changes to the zone rules, spawn or reward bundle start a fresh cycle. No offline time or missed-cycle backlog is accumulated.
- The inventory check includes normal storage and matching partial stacks. If the complete item bundle will not fit, the entire payout waits and retries every two seconds while the player remains eligible. It drops nothing. Leaving forfeits the pending bundle. Command-only rewards do not need inventory space.
- Console commands run after item delivery. External commands cannot be rolled back. A reported command failure is logged without automatically retrying the bundle. Check third-party command behavior with a test account.
- The plugin measures elapsed time with a monotonic clock. It checks active players every five ticks and looks for new occupants every 20 ticks. Area searches are limited to the current world. Player state and bars are removed on quit or disable.
- Use safe, open destinations on full blocks. Height and border checks always apply. Extra checks for solid ground, headroom, liquids and common hazards are enabled by default. AFKDX does not protect zones or bypass server idle kicks.

## Running on Folia

Use the same JAR. On Folia, look for `Folia entity and region schedulers active` in the startup log. On standard Paper, Spigot and Bukkit servers, the plugin runs one shared Bukkit timer.

- On Folia each player has a timer that follows their entity across regions. Inventory changes, menus, titles and bars run on that player's scheduler.
- Travel loads the destination chunk asynchronously, checks the destination on its owning region and returns to the player to recheck permissions and movement. AFKDX uses asynchronous teleportation and reports arrival after completion.
- Console rewards run on the global scheduler. Use commands from plugins that also support Folia. AFKDX cannot make a third-party command's own world or player access thread-safe.
- Reloads publish validated settings for each player's next update. If two admins change the same configuration at once, the second may need to retry.

See the [runtime test matrix](TESTING.md) for the exact builds checked and [Paper's scheduling guide](https://docs.papermc.io/paper/dev/folia-support/) for the platform model.

## Commands and permissions

| Player command | Effect |
| --- | --- |
| `/afk [id]` | Start travel to the default area or named destination |
| `/afk list` | Show accessible zones, your rewards and timings |
| `/afk status` | Show your current area, tier and remaining time |
| `/afk cancel` | Cancel a pending trip |

Players have `afkdx.use` and `afkdx.earn` by default. They are independent so you can allow walk-in earning without travel. `afkdx.instant` skips the countdown and defaults to false. Operators get `afkdx.admin` by default. If another plugin owns `/afk`, use `/afkdx:afk` or change that plugin's alias.

| Admin command | Effect |
| --- | --- |
| `/afkdx` or `/adx` | Open the dashboard |
| `/afkdx help` | List setup commands |
| `/afkdx wand`, `pos1`, `pos2` | Select opposite corners |
| `/afkdx create <id> [profile]` | Save the selection. Without a profile, the alphabetically first profile is used |
| `/afkdx edit <id>` | Open an area's settings |
| `/afkdx rename <id> <display name...>` | Change the visible name and keep the ID |
| `/afkdx color <id> <color or default>` | Set or reset the reward bar color |
| `/afkdx preview <id> [tier]` | Inspect the bar, items and commands without paying |
| `/afkdx resize <id>` | Replace bounds using a new selection that includes the existing spawn |
| `/afkdx setspawn <id>` | Save current location, yaw and pitch |
| `/afkdx default <id>` | Set the destination for plain /afk |
| `/afkdx profile <id> <profile>` | Assign a reward profile |
| `/afkdx interval <id> <seconds>` | Set 1–604800 seconds or 0 to inherit |
| `/afkdx remove <id> confirm` | Remove a zone and choose another available default if needed |
| `/afkdx list`, `/afkdx reload` | Inspect or reload configuration in game or from console |

Area IDs accept 1–32 lowercase letters, digits, hyphens or underscores. The IDs `list`, `help`, `status` and `cancel` are reserved.

## Building from source

Use a JDK 21+ and the included Gradle wrapper. Use JDK 25 for the newer API checks.

```powershell
.\gradlew.bat clean build
.\gradlew.bat test '-Papi=26.3-R0.1-SNAPSHOT'
```

On Linux or macOS, use `./gradlew clean build`. The default build compiles against Spigot API 1.21.11 with Java 21 bytecode. The Folia adapter resolves the additional public methods at startup. The JAR appears in `build/libs/`. Run the Java version required by the server, typically Java 21 for 1.21.11 and Java 25 for 26.x. See [Paper's Java requirements](https://docs.papermc.io/paper/getting-started/).
