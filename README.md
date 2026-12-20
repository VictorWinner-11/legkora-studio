# Legkora

Ich habe Legkora gebaut, weil ich in Minecraft eigene Items, Blöcke und Scripte will – ohne Java zu können.

## Downloads

- **Legkora Studio (Windows):** https://github.com/VictorWinner-11/legkora-studio/releases/tag/v1.0.0
- **Loader Mod:** `legkora-1.0.0.jar` (gleiches Release)
- **CurseForge:** https://www.curseforge.com/minecraft/mc-mods/legkora

## Was es kann

- Studio: Items, Blöcke, Rezepte, Sounds, Texturen (Pixel-Editor) und Scripte per Blockly
- Loader: lädt die erstellten Mods ins Spiel, Events wie Rechtsklick oder Block-Abbau
- Reload-Button im Mod-Menü, kein Neustart nötig

## Installation

1. Fabric für Minecraft 26.4 installieren (+ Fabric API in `mods/`).
2. `legkora-<version>.jar` in `mods/` legen.
3. Spiel starten → Button **Legkora** im Hauptmenü.

## Selbst bauen

```bash
gradle build                 # Loader: build/libs/legkora-<version>.jar
cd legkora-studio && npm install && npm run build   # Studio-Setup.exe
```

## License

MIT – siehe [LICENSE](LICENSE).
