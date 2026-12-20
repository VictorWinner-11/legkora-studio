# Legkora

**Visueller Mod-Baukasten für Minecraft (Fabric + Quilt) – führt visuell gebaute Mods (`.legkora`-Dateien) zur Laufzeit aus.**

Spieler legen `.legkora`-Dateien in den Ordner `legkora/` im Spielverzeichnis. Der Loader
parst, validiert und interpretiert sie: eigene Items, Blöcke, Rezepte, Konfiguration
und Ereignis-Skripte – ganz ohne Java-Kenntnisse.

- **Autor:** VictorWinner ([Modrinth](https://modrinth.com/user/VictorWinner))
- **Lizenz:** MIT
- **Mod-ID:** `legkora`
- **Java:** 21 · **Minecraft:** 26.4 (Mojang-Mappings) · **Fabric-Loader:** ≥ 0.20.1

---

## Installation (für Spieler)

1. Fabric (oder Quilt) für Minecraft 26.4 installieren.
2. Fabric-API und Cloth-Config-API in den `mods/`-Ordner legen.
3. `legkora-<version>.jar` in den `mods/`-Ordner legen.
4. `.legkora`-Dateien (z. B. aus **Legkora Studio** exportiert) in den Ordner
   `legkora/` im Spielverzeichnis legen.
5. Spiel starten. Im Hauptmenü erscheint der Button **Legkora** mit der
   Übersicht aller geladenen Mods.

## Bauen (für Entwickler)

```bash
gradle build        # Gradle 9.8.0, Java 21
```

Das fertige JAR liegt danach unter `build/libs/legkora-<version>.jar`.

## Projektstruktur

```text
legkora-loader/
├── build.gradle
├── gradle.properties
├── settings.gradle
├── LICENSE
├── README.md
└── src/main/
    ├── java/de/legkora/loader/
    │   ├── LegkoraMod.java            # Main-Entrypoint
    │   ├── LegkoraClient.java         # Client-Entrypoint (Hauptmenü-Button)
    │   ├── Legkora.java               # Konstanten & Logger
    │   ├── api/                       # GameAPI-Schnittstelle + Fabric-Implementierung
    │   ├── registry/                  # Mod-Registry, Item-/Block-Pool, Texturen, Rezepte
    │   ├── model/                     # LegkoraModEntry, ConfigField
    │   ├── interpreter/               # ValueEvaluator, Action-/Control-/ScriptRunner, Events, Scheduler
    │   ├── validator/                 # LegkoraValidator
    │   ├── ui/                        # Übersicht-, Detail-Screen, ClothConfig-Übersetzung
    │   └── util/                      # LegkoraPaths
    └── resources/
        ├── fabric.mod.json
        └── assets/legkora/ (icon.png, lang/de_de.json, lang/en_us.json)
```

## Das `.legkora`-Format (Kurzreferenz)

`.legkora`-Dateien sind JSON mit `"formatVersion": 1` (unbekannte Versionen werden
**nicht** geladen). Top-Level-Felder:

| Feld | Pflicht | Inhalt |
|---|---|---|
| `formatVersion` | ✅ | immer `1` |
| `generator` | ✅ | z. B. `"Legkora Studio 1.0"` |
| `metadata` | ✅ | `id` (`[a-z0-9_]`, max. 32 Zeichen), `name`, `author`, `description`, `icon`, `targetVersions`, `minLegkoraVersion` |
| `config` | ❌ | Felder: `number`, `boolean`, `choice`, `string` |
| `variables` | ❌ | `{ name, type, initial, scope }` – Scope `player` (Standard) oder `global` |
| `items` | ❌ | max. 16 pro Mod (eigene Items mit Textur, Rarity, `onUse`) |
| `blocks` | ❌ | max. 16 pro Mod (eigene Blöcke mit `drops`, `onBreak`, `onPlace`, `onRightClick`) |
| `recipes` | ❌ | `shaped` / `shapeless` Crafting-Rezepte |
| `scripts` | ❌ | `{ id, trigger, body }` – Trigger wie `onPlayerJoin`, `onItemUse`, `onTick`, … |

Texturen/Icons sind **polymorph**: `data:image/png;base64,...` (exportiert) oder ein
relativer Pfad wie `textures/items/zauberstab.png` (Quell-Format, relativ zum
`legkora/`-Ordner). Immer 16×16 PNG mit Alpha-Kanal.

### Beispiel

```json
{
  "formatVersion": 1,
  "generator": "Legkora Studio 1.0",
  "metadata": {
    "id": "zauberstab",
    "name": "Zauberstab",
    "author": "MaxMustermann",
    "targetVersions": ["26.4"],
    "minLegkoraVersion": "1.0.0"
  },
  "items": [
    { "id": "zauberstab", "name": "Zauberstab", "maxStack": 1, "rarity": "epic", "onUse": "script_use" }
  ],
  "scripts": [
    {
      "id": "script_use",
      "trigger": "onItemUse",
      "body": [
        { "type": "action", "action": "sendMessage", "params": { "text": "Blitz!" } },
        { "type": "action", "action": "strikeLightning", "params": { "target": "@s" } }
      ]
    }
  ]
}
```

## Laufzeitverhalten

- **Validierung:** `LegkoraValidator` prüft jede Datei. Fehler → Mod erscheint in der
  Übersicht rot und wird nicht geladen. Warnungen → Mod lädt, fehlerhafte Skript-Blöcke
  werden zur Laufzeit übersprungen (Fehler-Toleranz).
- **Aktivierung:** `legkora/config/enabled.json` mit `{ "enabled": ["id"] }`. Fehlt die
  Datei oder ist die Liste leer, sind **alle** Mods aktiv.
- **Konfiguration:** `legkora/config/<modId>.json`, atomar geschrieben (`.tmp` + rename),
  Werte außerhalb `min`/`max` werden geklemmt.
- **Variablen:** persistiert unter `legkora/variables/<modId>.json`, Scopes `player`/`global`.
- **Sicherheit:** max. 1 MB pro Datei, max. 10.000 Iterationen pro Schleife, max.
  32 Verschachtelungstiefe, max. 50 ms Wall-Clock pro Skript-Durchlauf, Aktionen mit
  `wait` werden über den Scheduler fortgesetzt.
- **Reload:** Button „Neu laden" in der Legkora-Übersicht oder `reloadOne(id)`.
  *Hinweis:* Eigene Items/Blöcke werden einmalig beim Spielstart registriert (fester
  Pool, max. 16 pro Mod); nach Hinzufügen neuer Items/Blöcke ist ein Neustart nötig.

## Experimentell

- **Rezepte** werden geparst und validiert; die Laufzeit-Registrierung nutzt eine
  reflexionsbasierte Injektion in den `RecipeManager` und ist als experimentell
  markiert (`LegkoraRecipeRegistrar`).
- **Texturen im Spiel:** Eigene Item-/Block-Texturen werden für v1.0 gecacht und in der
  UI angezeigt; ein vollständiges dynamisches Ressourcenpaket ist für eine spätere
  Version geplant.
