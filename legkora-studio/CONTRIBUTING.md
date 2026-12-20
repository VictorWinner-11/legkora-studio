# Contributing

Thanks for wanting to contribute to Legkora Studio!

## How to

1. Fork the repository and create a branch:
   `git checkout -b feature/my-feature`
2. Make your changes (Node 20+, `npm install`, `npm start` to test).
3. Follow the existing code style (plain JS, no build step in the renderer,
   all UI texts via `I18n.t(...)` - **German and English**).
4. Open a pull request with a clear description.

## Rules

- New UI strings must be added to **both** language files
  (`i18n.js`: `de` and `en`).
- New Blockly blocks need: block definition (`blocks.js`), entry in
  `ACTION_MAP` or value walk (`walker.js`) and possibly a validator rule.
- No dependencies beyond Electron, electron-builder, electron-updater and Blockly.
