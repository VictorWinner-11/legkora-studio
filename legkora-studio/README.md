# Legkora Studio

Windows editor for Legkora mods. I built it so items, blocks, recipes, textures
and scripts can be made without Java.

- Items, blocks, recipes, config, sounds, metadata
- Blockly script editor (triggers, actions, conditions, variables)
- Pixel texture editor (16x16)
- Project validator
- Dark mode, German/English, extension system (install extensions as ZIP)

## Usage

1. Create a project -> folder `%USERPROFILE%\Legkora Studio\projects\<name>\`
2. Edit in Legkora Studio, paint textures in the pixel editor
3. Save -> `project.legkora` + PNG files
4. Export -> one `.legkora` file (textures embedded)
5. Load it with the Legkora loader mod in Minecraft

## Development

```bash
npm install
npm start          # dev mode
npm run build      # Windows installer: build/Legkora Studio-Setup-x.y.z.exe
```

Requires Node 20+.

## Links

- Modrinth (not approved yet): https://modrinth.com/mod/legkora
- CurseForge: https://www.curseforge.com/minecraft/mc-mods/legkora

## License

MIT - see [LICENSE](LICENSE).
