## 2026.52.2 - 2026-12-26

### Before you update
- **Update RoyalSkyblock to 2026.52.4 at the same time.** Read its notes first, because its database can't go back without a backup. With an older RoyalSkyblock, the EcoMinions extension warns in the console and not everything below works.
- Back up `plugins/RoyalSkyblock/extensions/`, and replace the old extension jars instead of adding the new ones next to them.
- These extensions change no settings and no database tables, and no player data is moved.
- **Using AuraSkills?** It keeps one set of levels per player, shared by all of their profiles, Ironman ones too. The extension can't change that, and the console now says so at startup. If levels should belong to a profile, use EcoSkills.

### Features
- Collecting minions follow the island's own rule for dropped items, like hoppers do: `pickup-from-others` in RoyalSkyblock's gamemode files. It is on by default, so nothing changes unless you turned it off.
- Kills by a minion with `credit-owner: true` count for its owner only while they are on the island's profile, like a minion's other rewards.

### Fixes
- The `minion_owner_collect` trigger now gives the number of items that fitted into the minion.
- The list of different minions (`island-limit.unique-minions`, off by default) is handled more safely while eco's database can't be reached.

### Not tested
- The list of different minions while eco's MySQL database is down.

## 2026.52.1 - 2026-12-25

### Before you update
- **Update together with RoyalSkyblock 2026.52.2.** Read its notes first, because its database can't go back without a backup.
- Back up `plugins/RoyalSkyblock/extensions/`, and replace the old extension jars instead of adding the new ones next to them.
- **On by default:** minions on a loaded island now work while any coop member is online, not only the player who placed them. To leave this to EcoMinions, set `work-while-member-online: false` under a `coop:` section in `plugins/RoyalSkyblock/extensions/EcoMinions/config.yml`. Then reload RoyalSkyblock, and after that EcoMinions.
- An existing file does not get this section, so add it by hand if you need it. EcoMinions' own `config.yml` is not changed either.
- Effects in a minion's own config that need a player now reach its owner only while they are on the island's profile. A minion with `level-up-effects` waits with its next level while its owner is on another profile.

### Features
- Coop minions keep working when the player who placed them logs off and another member is online. Selling still waits for the player who placed the minion.

### Fixes
- EcoMobs mobs that are scaled to the island level spawn with full health.
- Player joins no longer make the EcoMinions extension read the database.

## 2026.52.0 - 2026-12-24

### Before you update
- **Update these together:** royalskyblock-extensions 2026.52.0, RoyalSkyblock 2026.52.1 and, if you use it, RoyalBazaar 2026.52.2. The EcoMinions extension switches itself off on an older RoyalSkyblock.
- Back up `plugins/RoyalSkyblock/extensions/` first, and replace the old extension jars instead of adding the new ones next to them.
- EcoMinions has limits of its own. Turn off `limits.per-player.enabled` and `limits.per-island.enabled` in `plugins/EcoMinions/config.yml`, or players stop at the lower limit. Leave `islands.privileges: true`.
- `minion_count_above` now counts the minions on the player's current island, whoever placed them. Lower the count in your own perk files if needed.
- An existing EcoMobs extension config keeps its `spawn-reasons` list; add `SCHEDULED` by hand if you want it.

### Features
- New AuraSkills extension, next to EcoSkills, EcoMobs, EcoMinions and MythicMobs.
- `/is minions` lists every minion on the island with its level, storage and fuel.
- Minion placeholders, and optional extra slots for placing many different minions. An existing EcoMinions extension config does not get the `island-limit.unique-minions` section, so add it by hand to use it.
- New triggers for what a player's minions kill, catch, breed, collect and make while idle, next to the one for mining.
- MythicMobs island mobs can follow the island level. Off by default.

### Fixes
- A minion belongs to its island's profile: only that profile can use it, and its sales go there.
- Minions of a deleted island no longer count toward EcoMinions' own per-player limit.

## 2026.50.1 - 2026-12-10

### Fixes
- EcoMobs, EcoSkills and EcoMinions hooks now log when they cannot read the plugin instead of failing silently (`b7279cb`)
- a typo in config.yml no longer switches mob strength scaling back on (`5736b8e`)

## 2026.50.0 - 2026-12-10

### Features
- minions left by a former coop member pass to the island owner (`ac22be2`)
- per-island minion limit (base + minions upgrade), enforced on MinionPlaceEvent (`1a583a0`)
- register RoyalSkyblock islands with EcoMinions' island API (`5b00dc7`)

### Fixes
- minion triggers skip cancelled EcoMinions events (`c820f55`)

### Other
- Count minions in unloaded chunks toward the island cap; read island members fresh (`1ece333`)
- Restart the coop minion sweep after eco reloads cancel it (`7c6f4a2`)
- Add minion_owner_mine, fired for the owner when their minion mines (`97b870a`)
- Leave minion_pickup, minion_place and minion_upgrade to EcoMinions (`06936f8`)

## 2026.41.0 - 2026-10-10

### Fixes
- don't repeat a changelog section when a release is retried (`873fe2b`)
- use the ISO week-year for release versions (`f7b7d67`)

### Documentation
- add AGENTS.md with the suite's development standards (`a0073dc`)

## 2026.39.1 — 2026-09-24

### 🐛 Fixes
- resolve EcoSkills classes from its own classloader (`d017859`)
- all-or-nothing trigger binding, expression count (`70c5297`)
- safe health scaling, reloadable config, spawn-reason filter (`fc42243`)

### 📝 Documentation
- add MIT license (`5715c56`)

## 2026.39.0 — 2026-09-23

### 📝 Documentation
- replace stale release-slot comment (`092ff66`)

### 🔧 Other
- paper-api 26.2.build.121-stable -> 26.2.build.123-stable (`8c09e55`)

## 2026.37.0 — 2026-09-13

### 🐛 Fixes
- release at 10:00 Central or later, not exactly 10:00 (`b481dc3`)

## 2026.36.1 — 2026-09-06

### 🐛 Fixes
- derive the RoyalSkyblock version from the host build (`90cf6d3`)

## 2026.36.0 — 2026-09-06

### ✨ Features
- MythicMobs island-mob adapter (`a46585b`)
- EcoMinions adapter (written, blocked on toolchain) + fix dependency source (`e7e64d9`)
- EcoMobs adapter, with the config that belongs to it (`ad48ba8`)
- EcoSkills adapter, and the extensions project it lives in (`6fe0154`)

### 🐛 Fixes
- take release jars from the declared modules, not a glob (`86ffe5f`)
- compile against RoyalSkyblock 2026.36.0 (`ed10587`)
- declare the minion_count_above argument without the default-argument bridge (`26db7fd`)
- recompile against eco 2026.35 and libreforge 2026.35.1 (`602e3f2`)

### 📝 Documentation
- state the Paper 26.2-or-newer requirement (`84af1e3`)

