# RoyalSkyblock Extensions

Adapters that teach RoyalSkyblock to use other plugins. One module per backend, one jar each, dropped
in `plugins/RoyalSkyblock/extensions/`.

| Extension | Needs | Gives RoyalSkyblock |
| --- | --- | --- |
| `EcoSkills` | EcoSkills | skill levels and stats — island mob tiers, intimidation |
| `AuraSkills` | AuraSkills | the same from AuraSkills (`island-mobs.progression: auraskills`, `combat-skill: fighting`) |
| `EcoMobs` | EcoMobs | island mobs spawned from EcoMobs configs (`island-mobs.provider: ecomobs`), scaled by island level |
| `MythicMobs` | MythicMobs | island mobs spawned from MythicMobs configs (`island-mobs.provider: mythicmobs`), optionally at a level that follows the island's |
| `EcoMinions` | EcoMinions | minions that belong to islands: see [below](#ecominions) |

**AuraSkills and profiles.** AuraSkills keeps one set of levels per player, not one per RoyalSkyblock profile. What
a player levels up on one profile, and the stats that come with it, also counts on their other ones, Ironman
included. This extension can't change that, and the console says so at startup. If levels should belong to a
profile, use EcoSkills: its levels follow the profile.

## EcoMinions

**Who may use a minion.** Island roles decide: members place and use minions, co-owners and the owner
pick them up. A player can only use a minion from the profile its island belongs to, including minions
they placed themselves, so items can't move between one player's profiles. Sales, and effects in a minion's
own config that need a player, reach the owner only while they are on the island's profile; a minion with
`level-up-effects` waits with its next level until then. When a coop member leaves, their minions stay and pass to the island's owner.
All of this is for minions on islands; EcoMinions' `disabled-in-worlds` keeps them out of other worlds.

**When they work.** While the island is loaded and any member is online, not only the player who placed them. This
switches on EcoMinions' `islands.active-while-member-online` for you, without touching its file;
`coop.work-while-member-online: false` leaves it to EcoMinions. Selling waits for the player who placed the
minion. EcoMinions pays the time an island was unloaded when it loads again with a member online.

**How many an island may hold.** `island-limit.base` plus the `minions` upgrade, shared by everyone on
the island, plus slots for placing many different minions if `island-limit.unique-minions` is on.

> Turn EcoMinions' own limits off in `plugins/EcoMinions/config.yml`, or both apply and players stop at
> the lower one: `limits.per-player.enabled: false` and `limits.per-island.enabled: false`. The console
> warns at startup while they get in the way. Leave `islands.privileges: true`; the roles above need it.

**`/is minions`** lists every minion on the island with its level, storage, fuel and who placed it.

**Placeholders**, for the player's current island: `%royalskyblock_minions%`,
`%royalskyblock_minions_limit%`, `%royalskyblock_minions_free%`, `%royalskyblock_minions_unique%`.

**For perks and other eco configs:**

| Id | |
| --- | --- |
| `minion_count_above` (condition) | the player's current island has more than `count` minions, whoever placed them |
| `minion_fuel` (trigger) | the player fuels a minion |
| `minion_owner_mine`, `minion_owner_kill`, `minion_owner_catch`, `minion_owner_breed`, `minion_owner_collect` (triggers) | one of the player's minions did this; the value is the number of items (1 for breeding; for collecting, those that fitted into the minion) |
| `minion_owner_offline` (trigger) | one of the player's minions is given what it made while idle; the value is the number of items |

The owner triggers fire while the owner is online and on the island's profile. The text is the minion's
type id. EcoMinions registers its own `minion_pickup`, `minion_place` and others, but its working triggers
only reach the minion, not the player.

Settings are in `plugins/RoyalSkyblock/extensions/EcoMinions/config.yml` and apply on a RoyalSkyblock
reload.

---

## The idea

**Install the plugin *and* its extension.** EcoSkills alone does nothing for RoyalSkyblock; the core
carries no EcoSkills code and no check for the plugin's name. The adapter is the integration.

That is the whole point of the split. Adding MythicMobs support is a new module here — it changes
nothing in RoyalSkyblock and nothing in any other extension.

## How an adapter works

RoyalSkyblock exposes a registry, `RoyalSkyblockPlugin.integrations()`, with one SPI per kind of
backend:

- `IslandMobProvider` — spawns a configured mob by id
- `ProgressionProvider` — reads a named skill or stat for a player

It also takes extra placeholders (`registerPlaceholder`) and `/is` subcommands (`registerSubcommand`).

An adapter registers an implementation and is done. RoyalSkyblock selects between registered backends
by id from its own config (`island-mobs.provider`, `island-mobs.progression`).

### Three rules that come from how eco loads extensions

**Register in `onEnable`.** eco enables extensions *before* the host's own enable, which is exactly
what makes this work: everything registered is in place by the time RoyalSkyblock reads it.

**Touch no host services there.** The same ordering means `islands()`, `worlds()` and `storage()` do
not exist yet. Anything needing them belongs in `onAfterLoad`.

**Never throw.** An extension that throws in `onEnable` **disables the host**. These adapters are
reflective glue against plugins that update on their own schedule, so every registration is wrapped:
a broken adapter logs and registers nothing, and the server still boots. A broken integration should
cost one jar, not the server.

### Writing a new one

Copy the closest existing module — `mythicmobs` for a mob plugin, `ecoskills` for a skills plugin —
and change three things: the provider implementation, the `main:` class in `extension.yml`, and the
jar name in `build.gradle.kts`. Add the module to `settings.gradle.kts`. If the target plugin
publishes a real Maven artifact, compile against it (`mythicmobs` and `auraskills` do); if it only ships a shaded
jar, go reflective against declared return types (`ecoskills` and `ecomobs` do). That is the whole
job: implement the SPI, register it in `onEnable`, never throw.

## Configs

An adapter gets a config file **only when it has a decision of its own to make.**

`EcoSkills` has none, and that is correct rather than missing: it does not define skills — EcoSkills
does — and *which* skill counts as "combat" is `island-mobs.combat-skill` in RoyalSkyblock's config,
because that is a fact about island mobs, not about EcoSkills. `AuraSkills` has none either.
`MythicMobs` has only the level its island mobs spawn at; what a level does is in the mob's own config.

Where an adapter does need config, it goes in `plugins/RoyalSkyblock/extensions/<Name>/` — never the
host's folder. `Extension.getDataFolder()` returns the *host's* directory, so an adapter must build
its own path.

## Turning one off

Delete the jar. That is the real off switch.

`extensions.disabled` in RoyalSkyblock's `config.yml` also stops one loading, for isolating a fault
without file access — at the cost of a jar being present no longer meaning it is running.

## Building

```powershell
.\tools\install-deps.ps1     # once, and after any RoyalSkyblock API change
.\gradlew.bat build          # -> */build/libs/<Name>.jar
```

`install-deps.ps1` expects a RoyalSkyblock checkout next to this one (`../RoyalSkyblock`), built;
pass `-SkyblockJar <path>` if yours is elsewhere. On Linux or macOS, build with `./gradlew build`.

CI builds work on `dev` against RoyalSkyblock's `dev`. A PR to `main` is built twice: against RoyalSkyblock's latest release, which is what a release compiles
against and is the check that must pass, and against RoyalSkyblock's `main`, as a non-blocking
early warning that the host is about to break an adapter.

Requires JDK 25 to build; the adapters run inside RoyalSkyblock on a 26.2-or-newer server.
RoyalSkyblock is not published anywhere the build can reach, so `install-deps.ps1` installs the jar
the server actually runs into the local Maven repository — compiling against the running jar means an
extension meets exactly the API it was built for. eco and libreforge, by contrast, come from
`repo.auxilor.io` as published artifacts; never install those from server jars (their relocated
Kotlin is unreadable to the Kotlin compiler).

The build is **Gradle, not Maven**, for one load-bearing reason: modules that register libreforge
elements (`ecominions`) compile Kotlin against libreforge, and only the `libreforge-gradle-plugin` —
the same toolchain RoyalSkyblock itself builds with — resolves libreforge correctly. The published
`com.willfp:libreforge` Maven artifact is an empty stub. The git history of `ecominions/BLOCKED.md`
has the full autopsy.
