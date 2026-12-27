# RoyalSkyblock Extensions

Add-on jars that connect [RoyalSkyblock](https://github.com/RoyalMCPlugins/RoyalSkyblock) to other plugins. Each extension is its own jar, so take only the ones you need.

- **EcoMinions:** minions that belong to islands, with a limit per island
- **EcoMobs** and **MythicMobs:** night mobs on islands
- **EcoSkills** and **AuraSkills:** skill levels and stats for island mobs

## Requirements

RoyalSkyblock 2026.52.4 or newer and what it needs, plus the plugin each extension is for. Put the jars in `plugins/RoyalSkyblock/extensions/`.

## Documentation

- [Setup and configuration](https://royalmcplugins.github.io/plugins/skyblock-extensions/)
- [Writing an extension](https://royalmcplugins.github.io/developers/skyblock-extensions)

## Download

[GitHub releases](https://github.com/RoyalMCPlugins/royalskyblock-extensions/releases)

## Building

Needs JDK 25 and a [RoyalSkyblock jar in your local Maven repository](https://royalmcplugins.github.io/developers/skyblock-extensions#building-against-royalskyblock). Use the version you installed there. The jars are in `*/build/libs/`. On Windows, `tools/install-deps.ps1` installs RoyalSkyblock for you from a built checkout next to this one, and the build is `gradlew.bat build`.

```bash
./gradlew build -Proyalskyblock-version=<version>
```

## License

[MIT](LICENSE)
