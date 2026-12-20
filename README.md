# Legkora

**A visual modding toolkit for Minecraft (Fabric):** Legkora Studio lets you build your own mods visually, and the Legkora loader executes them in-game – no Java knowledge required.

- **Author:** VictorWinner ([Modrinth](https://modrinth.com/user/VictorWinner))
- **License:** MIT
- **Mod ID:** `legkora`
- **Java:** 21 · **Minecraft:** 26.4 (Mojang mappings) · **Fabric Loader:** ≥ 0.20.1

---

## Downloads

- **Legkora Studio (Windows installer):** https://github.com/VictorWinner-11/legkora-studio/releases/tag/v1.0.0
- **Loader mod (`legkora-1.0.0.jar`):** same release, or build from source (see below)
- **CurseForge:** https://www.curseforge.com/minecraft/mc-mods/legkora

## Features

### Legkora Studio (Electron app)
- Visual editors for **items, blocks, recipes, config, sounds and metadata**
- **Blockly visual scripting**: triggers, actions, conditions, loops, variables
- Pixel texture editor + vanilla item/block templates
- Music discs (jukebox) and sound import in any format (auto-converted to OGG)
- Project validator with clear error messages
- Dark mode and **extension system** (install extensions as ZIP, e.g. an AI assistant)

### Legkora Loader Mod (Fabric)
- Registers custom items, blocks, recipes, sounds and jukebox discs in-game
- Executes visual scripts on events: player join/leave/death, block break/place,
  right-click, item use, chat, tick, damage taken
- **Reload** button in the Legkora mod menu – reload mods without restarting

## Installation (for players)

1. Install **Fabric** for Minecraft 26.4.
2. Put Fabric API (and Cloth Config API) into the `mods/` folder.
3. Put `legkora-<version>.jar` into the `mods/` folder.
4. Start the game. The **Legkora** button in the main menu shows all loaded mods.
   (`.legkora` project files are exported from Legkora Studio and loaded by the mod.)

## Building (for developers)

```bash
gradle build        # Gradle 9.x, Java 21
```

The finished JAR is written to `build/libs/legkora-<version>.jar`.

### Legkora Studio

```bash
cd legkora-studio
npm install
npm run build       # produces build/Legkora Studio-Setup-1.0.0.exe (NSIS)
```

## Project structure

```text
├── build.gradle, settings.gradle   # Loader (Gradle)
├── src/                            # Loader source (Java, Fabric)
└── legkora-studio/                 # Studio (Electron + Blockly)
    ├── src/                        # Main process, preload, renderer
    ├── assets/                     # Icons + vanilla game assets
    └── extensions/                 # Bundled example extensions (AI assistant)
```

## License

MIT – see [LICENSE](LICENSE).
