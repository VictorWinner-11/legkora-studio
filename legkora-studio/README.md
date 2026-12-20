# Legkora Studio

Visueller Mod-Baukasten für [Legkora](https://modrinth.com/user/VictorWinner) –
Electron-Desktop-App (Windows) mit Blockly-Skript-Editor, Pixel-Editor für
Minecraft-Texturen (16×16) und Export als einzelne `.legkora`-Datei.

**Autor:** VictorWinner · **Lizenz:** MIT

## Features

- 🧩 **Blockly-Skripte** – 40 Blöcke: Trigger, Aktionen, Kontrollen, Werte
- 🎨 **Pixel-Editor** – 16×16 Texturen direkt in der App malen (Stift, Radierer,
  Füllen, Pipette, Linie, Rechteck, Undo/Redo)
- 📦 **Projekt-Ordner** – Texturen als separate PNGs, extern mit GIMP/Photoshop
  bearbeitbar und versionierbar
- 📤 **Export** – alles (inkl. Texturen, Base64) in eine `.legkora`-Datei
- 📥 **Import** – `.legkora` zurück in ein Projekt-Ordner-Format entpacken
- ✅ **Validator** – prüft das Projekt nach den Regeln des Legkora-Loaders 7.14
- 🌐 **Zweisprachig** – Deutsch & Englisch, umschaltbar
- 🔄 **Auto-Update** – über GitHub Releases (electron-updater)

## Workflow

```
1. Projekt anlegen → Ordner %USERPROFILE%\Legkora Studio\projects\<name>\
2. In Legkora Studio arbeiten, Texturen im Pixel-Editor malen
3. Speichern → project.legkora + PNG-Dateien im Ordner
4. Exportieren → eine .legkora-Datei (alles Base64 eingebettet)
5. .legkora-Datei in .minecraft/legkora/ legen
6. Legkora-Loader lädt sie
```

## Entwicklung

```bash
npm install
npm start
```

Voraussetzung: Node 20+.

## Build (Windows NSIS-Setup)

```bash
npm run build
```

Erzeugt `build/Legkora Studio-Setup-x.y.z.exe`.

## Lizenz

MIT – siehe [LICENSE](LICENSE).
