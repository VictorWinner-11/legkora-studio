# Contribution Guidelines

Danke, dass du zu Legkora Studio beitragen möchtest!

## Vorgehen

1. Forke das Repository und erstelle einen Branch:
   `git checkout -b feature/mein-feature`
2. Nimm deine Änderungen vor (Node 20+, `npm install`, `npm start` zum Testen).
3. Halte dich an den bestehenden Code-Stil (Plain JS, keine Build-Schritte im
   Renderer, alle UI-Texte über `I18n.t(...)` – **Deutsch und Englisch**).
4. Reiche einen Pull Request mit klarer Beschreibung ein.

## Regeln

- Neue UI-Strings müssen in **beide** Sprachdateien (`i18n.js`: `de` und `en`).
- Neue Blockly-Blöcke brauchen: Blockdefinition (`blocks.js`), Eintrag in
  `ACTION_MAP` bzw. Wert-Walk (`walker.js`) und ggf. Validator-Regel.
- Keine Abhängigkeiten außer Electron, electron-builder, electron-updater und Blockly.
