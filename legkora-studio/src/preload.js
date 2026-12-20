const { contextBridge, ipcRenderer } = require("electron");

contextBridge.exposeInMainWorld("legkoraAPI", {
  listProjects: () => ipcRenderer.invoke("projects:list"),
  loadProject: (n) => ipcRenderer.invoke("projects:load", n),
  saveProject: (n, j) => ipcRenderer.invoke("projects:save", n, j),
  deleteProject: (n) => ipcRenderer.invoke("projects:delete", n),
  newProject: (n) => ipcRenderer.invoke("projects:new", n),
  renameProject: (o, n) => ipcRenderer.invoke("projects:rename", o, n),
  openProjectFolder: (n) => ipcRenderer.invoke("projects:openFolder", n),
  importProject: () => ipcRenderer.invoke("projects:import"),
  exportProject: (n, j) => ipcRenderer.invoke("projects:export", n, j),

  // Texturen
  saveTexture: (p, k, id, d) => ipcRenderer.invoke("textures:save", p, k, id, d),
  loadTexture: (p, r) => ipcRenderer.invoke("textures:load", p, r),
  deleteTexture: (p, r) => ipcRenderer.invoke("textures:delete", p, r),
  hasIcon: (p) => ipcRenderer.invoke("textures:hasIcon", p),
  pickTexture: (p, k) => ipcRenderer.invoke("textures:pick", p, k),
  pickSound: (p) => ipcRenderer.invoke("sounds:pick", p),

  // Vanilla-Minecraft-Texturen (aus dem Resource-Pack)
  listVanillaTextures: (kind) => ipcRenderer.invoke("assets:list", kind),
  readVanillaTexture: (kind, name) => ipcRenderer.invoke("assets:read", kind, name),
  readVanillaGui: (name) => ipcRenderer.invoke("assets:readGui", name),
  readVanillaLang: (lang) => ipcRenderer.invoke("assets:readLang", lang),

  // Dateiassociation + Menü
  onOpenFile: (cb) => ipcRenderer.on("legkora:open-file", (e, p) => cb(p)),
  onMenu: (ch, cb) => {
    const valid = [
      "menu:new-project", "menu:open-project", "menu:save", "menu:save-as",
      "menu:export", "menu:import", "menu:about",
    ];
    if (valid.includes(ch)) ipcRenderer.on(ch, () => cb());
  },
  getAppInfo: () => ipcRenderer.invoke("app:info"),

  // Schließen-Warnung bei ungespeicherten Änderungen
  onRequestClose: (cb) => ipcRenderer.on("app:request-close", () => cb()),
  confirmClose: (dirty) => ipcRenderer.invoke("app:confirm-close", dirty),
  doClose: () => ipcRenderer.send("app:do-close"),

  // Erweiterungen
  extensions: {
    list: () => ipcRenderer.invoke("extensions:list"),
    rendererScripts: () => ipcRenderer.invoke("extensions:rendererScripts"),
    commands: () => ipcRenderer.invoke("extensions:commands"),
    install: () => ipcRenderer.invoke("extensions:install"),
    remove: (id) => ipcRenderer.invoke("extensions:remove", id),
    onCommand: (extId, cb) => ipcRenderer.on(`ext:${extId}:command`, (e, cmd) => cb(cmd)),
    onChanged: (cb) => ipcRenderer.on("extensions:changed", () => cb()),
    sendCommand: (extId, cmd) => ipcRenderer.send("extensions:command", extId, cmd),
  },
});
