# Legkora

I built Legkora so that making mods in Minecraft is easy and accessible,
even if you cannot code in Java.

## Downloads

- **Legkora Studio (Windows):** https://github.com/VictorWinner-11/legkora-studio/releases/tag/v1.0.0
- **Loader mod:** `legkora-1.0.0.jar` (same release)
- **CurseForge:** https://www.curseforge.com/minecraft/mc-mods/legkora
- **Modrinth:** https://modrinth.com/mod/legkora (not approved yet)

## What it can do

- Studio: items, blocks, recipes, sounds, textures (pixel editor) and scripts with Blockly
- Loader: loads your mods in game, events like right-click or block break
- Reload button in the mod menu, no restart needed
- Default language: English, German optional

## Installation

1. Install Fabric for Minecraft 26.4 (+ Fabric API in `mods/`).
2. Put `legkora-<version>.jar` in `mods/`.
3. Start the game, open the **Legkora** button in the main menu.

## Build yourself

```bash
gradle build                 # loader: build/libs/legkora-<version>.jar
cd legkora-studio && npm install && npm run build   # Studio setup exe
```

## License

MIT, see [LICENSE](LICENSE).
