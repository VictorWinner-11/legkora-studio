const { app, BrowserWindow, Menu, ipcMain, dialog, shell } = require("electron");
const path = require("path");
const fs = require("fs");
const { spawn } = require("child_process");
const os = require("os");

let mainWindow = null;

// ---------------------------------------------------------------- Erweiterungen
const EXT_ROOT = path.join(os.homedir(), "Legkora Studio", "extensions");
const loadedExtensions = new Map(); // id -> { manifest, dir, commands: Map }

function getExtDir(id) { return path.join(EXT_ROOT, id); }

function readManifest(dir) {
  try {
    const m = JSON.parse(fs.readFileSync(path.join(dir, "extension.json"), "utf8"));
    if (!m.id || !m.name) return null;
    return m;
  } catch { return null; }
}

function listExtensions() {
  const out = [];
  if (!fs.existsSync(EXT_ROOT)) return out;
  for (const entry of fs.readdirSync(EXT_ROOT, { withFileTypes: true })) {
    if (!entry.isDirectory()) continue;
    const m = readManifest(path.join(EXT_ROOT, entry.name));
    if (m) out.push({ id: m.id, name: m.name, version: m.version || "", description: m.description || "" });
  }
  return out;
}

function extensionApi(manifest, dir) {
  const record = loadedExtensions.get(manifest.id);
  return {
    manifest,
    // Eigener IPC-Kanal: ext:<id>:<channel>
    on: (channel, handler) => ipcMain.on(`ext:${manifest.id}:${channel}`, (e, ...args) => handler(...args)),
    handle: (channel, handler) => ipcMain.handle(`ext:${manifest.id}:${channel}`, (e, ...args) => handler(...args)),
    send: (channel, ...args) => { if (mainWindow) mainWindow.webContents.send(`ext:${manifest.id}:${channel}`, ...args); },
    onCommand: (id, cb) => { if (record) record.commands.set(id, cb); },
    storage: {
      get: (key, fallback) => {
        try {
          const f = path.join(dir, "storage.json");
          const data = fs.existsSync(f) ? JSON.parse(fs.readFileSync(f, "utf8")) : {};
          return data[key] !== undefined ? data[key] : fallback;
        } catch { return fallback; }
      },
      set: (key, value) => {
        const f = path.join(dir, "storage.json");
        const data = fs.existsSync(f) ? JSON.parse(fs.readFileSync(f, "utf8")) : {};
        data[key] = value;
        fs.writeFileSync(f, JSON.stringify(data, null, 2), "utf8");
      },
    },
    log: (...args) => console.log(`[Legkora Ext ${manifest.id}]`, ...args),
  };
}

function loadExtensions() {
  fs.mkdirSync(EXT_ROOT, { recursive: true });
  loadedExtensions.clear();
  for (const entry of fs.readdirSync(EXT_ROOT, { withFileTypes: true })) {
    if (!entry.isDirectory()) continue;
    const dir = path.join(EXT_ROOT, entry.name);
    const manifest = readManifest(dir);
    if (!manifest) continue;
    const record = { manifest, dir, commands: new Map() };
    loadedExtensions.set(manifest.id, record);
    if (manifest.main) {
      try {
        const mainPath = path.join(dir, manifest.main);
        delete require.cache[require.resolve(mainPath)];
        require(mainPath)(extensionApi(manifest, dir));
      } catch (e) {
        console.error(`[Legkora Ext ${manifest.id}] Haupt-Skript fehlgeschlagen:`, e);
      }
    }
  }
}

// Beispiel-Erweiterung (KI-Assistent) beim ersten Start installieren
function ensureExampleExtension() {
  const src = path.join(__dirname, "..", "extensions", "ai-assistant");
  const dst = path.join(EXT_ROOT, "ai-assistant");
  if (!fs.existsSync(src) || fs.existsSync(dst)) return;
  try {
    // fs.cpSync funktioniert nicht mit app.asar → Dateien einzeln kopieren
    fs.mkdirSync(dst, { recursive: true });
    for (const f of fs.readdirSync(src)) {
      const s = path.join(src, f);
      if (fs.statSync(s).isFile()) {
        fs.writeFileSync(path.join(dst, f), fs.readFileSync(s));
      }
    }
    console.log("[Legkora] Beispiel-Erweiterung ai-assistant installiert");
  } catch (e) {
    console.error("[Legkora] Example-Extension fehlgeschlagen:", e);
  }
}

ipcMain.handle("extensions:list", () => listExtensions());

ipcMain.handle("extensions:rendererScripts", () => {
  const out = [];
  for (const { manifest, dir } of loadedExtensions.values()) {
    if (manifest.renderer) out.push({ id: manifest.id, file: path.join(dir, manifest.renderer) });
  }
  return out;
});

ipcMain.handle("extensions:commands", () => {
  const out = [];
  for (const { manifest } of loadedExtensions.values()) {
    for (const c of manifest.commands || []) out.push({ ext: manifest.id, ...c });
  }
  return out;
});

ipcMain.handle("extensions:install", async () => {
  const r = await dialog.showOpenDialog(mainWindow, {
    title: "Legkora-Erweiterung installieren",
    filters: [{ name: "Legkora Extension", extensions: ["zip"] }],
    properties: ["openFile"],
  });
  if (r.canceled || !r.filePaths.length) return { ok: false, error: "Abgebrochen" };
  const zip = r.filePaths[0];
  const tmp = fs.mkdtempSync(path.join(os.tmpdir(), "legkora-ext-"));
  try {
    const ps = spawn("powershell.exe", ["-NoProfile", "-Command",
      `Expand-Archive -LiteralPath '${zip.replace(/'/g, "''")}' -DestinationPath '${tmp}' -Force`]);
    const code = await new Promise((res) => ps.on("close", res));
    if (code !== 0) return { ok: false, error: "ZIP konnte nicht entpackt werden" };
    // Entweder enthalt das ZIP einen Unterordner oder die Dateien liegen direkt darin
    let source = tmp;
    const sub = fs.readdirSync(tmp, { withFileTypes: true });
    if (sub.length === 1 && sub[0].isDirectory() &&
        fs.existsSync(path.join(tmp, sub[0].name, "extension.json"))) {
      source = path.join(tmp, sub[0].name);
    }
    const manifest = readManifest(source);
    if (!manifest) return { ok: false, error: "extension.json fehlt oder ungültig" };
    const dst = getExtDir(manifest.id);
    fs.rmSync(dst, { recursive: true, force: true });
    fs.cpSync(source, dst, { recursive: true });
    loadExtensions();
    if (mainWindow) mainWindow.webContents.send("extensions:changed");
    return { ok: true, name: manifest.name };
  } finally {
    fs.rmSync(tmp, { recursive: true, force: true });
  }
});

ipcMain.handle("extensions:remove", async (e, id) => {
  if (!loadedExtensions.has(id)) return { ok: false, error: "Nicht installiert" };
  fs.rmSync(getExtDir(id), { recursive: true, force: true });
  loadExtensions();
  if (mainWindow) mainWindow.webContents.send("extensions:changed");
  return { ok: true };
});

ipcMain.on("extensions:command", (e, extId, commandId) => {
  const rec = loadedExtensions.get(extId);
  if (!rec) return;
  const cb = rec.commands.get(commandId);
  if (cb) cb();
  else if (mainWindow) mainWindow.webContents.send(`ext:${extId}:command`, commandId);
});

// ---------------------------------------------------------------- Pfade

function getProjectsRoot() {
  return path.join(os.homedir(), "Legkora Studio", "projects");
}
function getProjectDir(name) {
  return path.join(getProjectsRoot(), name);
}
function getProjectFile(name) {
  return path.join(getProjectDir(name), "project.legkora");
}
function getBackupRoot() {
  return path.join(os.homedir(), "Legkora Studio", "backups");
}
function ensureRoots() {
  fs.mkdirSync(getProjectsRoot(), { recursive: true });
  fs.mkdirSync(getBackupRoot(), { recursive: true });
}

// ---------------------------------------------------------------- Fenster

function createWindow() {
  mainWindow = new BrowserWindow({
    width: 1400,
    height: 900,
    minWidth: 1000,
    minHeight: 600,
    title: "Legkora Studio",
    icon: path.join(__dirname, "..", "assets", "icon.png"),
    webPreferences: {
      contextIsolation: true,
      nodeIntegration: false,
      preload: path.join(__dirname, "preload.js"),
    },
  });

  // Externe Links (Modrinth/Discord) im Standardbrowser öffnen, nie in der App
  mainWindow.webContents.setWindowOpenHandler(({ url }) => {
    if (/^https?:/i.test(url)) shell.openExternal(url);
    return { action: "deny" };
  });
  mainWindow.webContents.on("will-navigate", (e, url) => {
    if (!url.startsWith("file:")) {
      e.preventDefault();
      if (/^https?:/i.test(url)) shell.openExternal(url);
    }
  });

  // Keine native Menüleiste – alle Funktionen sitzen in der Werkzeugleiste
  // der App. Tastenkürzel werden unten per before-input-event behalten.
  Menu.setApplicationMenu(null);
  bindAccelerators(mainWindow);
  mainWindow.loadFile(path.join(__dirname, "renderer", "index.html"));

  // Warnung beim Schließen, wenn ungespeicherte Änderungen vorliegen
  mainWindow.on("close", (e) => {
    if (forceClose) return;
    e.preventDefault();
    mainWindow.webContents.send("app:request-close");
  });

  mainWindow.on("closed", () => { mainWindow = null; });
}

let forceClose = false;

ipcMain.on("app:do-close", () => {
  forceClose = true;
  if (mainWindow) mainWindow.close();
});

ipcMain.handle("app:confirm-close", async (event, dirty) => {
  if (!dirty) return "close";
  const r = await dialog.showMessageBox(mainWindow, {
    type: "warning",
    title: "Ungespeicherte Änderungen",
    message: "Das Projekt hat ungespeicherte Änderungen.",
    detail: "Möchtest du das Projekt speichern, bevor du Legkora Studio schließt?",
    buttons: ["Speichern", "Nicht speichern", "Abbrechen"],
    defaultId: 0,
    cancelId: 2,
    noLink: true,
  });
  return r.response; // 0 = Speichern, 1 = Nicht speichern, 2 = Abbrechen
});

// ---------------------------------------------------------------- Tastenkürzel
// Ersetzt die Acceleratoren des entfernten Menüs (Strg+N/O/S/E/I, F11, F12).

function bindAccelerators(win) {
  const shortcuts = [
    { key: "n", ctrl: true, send: "menu:new-project" },
    { key: "o", ctrl: true, send: "menu:open-project" },
    { key: "s", ctrl: true, send: "menu:save" },
    { key: "s", ctrl: true, shift: true, send: "menu:save-as" },
    { key: "e", ctrl: true, send: "menu:export" },
    { key: "i", ctrl: true, send: "menu:import" },
    { key: "F12", ctrl: false, send: null, devtools: true },
  ];
  win.webContents.on("before-input-event", (event, input) => {
    if (input.type !== "keyDown") return;
    for (const sc of shortcuts) {
      if (input.key.toLowerCase() !== sc.key.toLowerCase()) continue;
      if (!!input.control !== !!sc.ctrl) continue;
      if (!!input.shift !== !!sc.shift) continue;
      if (sc.devtools) {
        win.webContents.toggleDevTools();
      } else {
        sendMenu(sc.send);
      }
      event.preventDefault();
      return;
    }
  });
}

function sendMenu(channel) {
  if (mainWindow) mainWindow.webContents.send(channel);
}


// ---------------------------------------------------------------- IPC: Projekte

ipcMain.handle("projects:list", () => {
  ensureRoots();
  const out = [];
  for (const entry of fs.readdirSync(getProjectsRoot(), { withFileTypes: true })) {
    if (!entry.isDirectory()) continue;
    const f = getProjectFile(entry.name);
    if (!fs.existsSync(f)) continue;
    out.push({ name: entry.name, modified: fs.statSync(f).mtime.toISOString() });
  }
  out.sort((a, b) => b.modified.localeCompare(a.modified));
  return out;
});

ipcMain.handle("projects:load", (event, name) => {
  const file = getProjectFile(name);
  if (!fs.existsSync(file)) throw new Error("Projekt nicht gefunden: " + name);
  return JSON.parse(fs.readFileSync(file, "utf8"));
});

ipcMain.handle("projects:save", (event, name, json) => {
  const dir = getProjectDir(name);
  const file = path.join(dir, "project.legkora");
  fs.mkdirSync(getBackupRoot(), { recursive: true });
  fs.mkdirSync(dir, { recursive: true });
  const content = JSON.stringify(json, null, 2);

  // Backup
  if (fs.existsSync(file)) {
    const stamp = new Date().toISOString().replace(/[:.]/g, "-").slice(0, 19);
    try {
      fs.copyFileSync(file, path.join(getBackupRoot(), `${name}_${stamp}.legkora`));
    } catch (e) { /* Backup ist optional */ }
  }
  // Alte Backups (>20) aufräumen
  try {
    const backups = fs.readdirSync(getBackupRoot())
      .filter(f => f.startsWith(name + "_")).sort().reverse();
    backups.slice(20).forEach(f => {
      try { fs.unlinkSync(path.join(getBackupRoot(), f)); } catch (e) {}
    });
  } catch (e) {}

  // Atomar
  const tmp = file + ".tmp";
  fs.writeFileSync(tmp, content, "utf8");
  fs.renameSync(tmp, file);
  return { ok: true, file };
});

ipcMain.handle("projects:delete", (event, name) => {
  const dir = getProjectDir(name);
  if (!dir.startsWith(getProjectsRoot())) throw new Error("Ungültiger Pfad");
  fs.rmSync(dir, { recursive: true, force: true });
  return { ok: true };
});

ipcMain.handle("projects:new", (event, name) => {
  if (!/^[a-zA-Z0-9_\- äöüÄÖÜß]+$/.test(name)) throw new Error("Ungültiger Name");
  const dir = getProjectDir(name);
  if (fs.existsSync(dir)) throw new Error("Projekt existiert bereits");
  fs.mkdirSync(path.join(dir, "textures", "items"), { recursive: true });
  fs.mkdirSync(path.join(dir, "textures", "blocks"), { recursive: true });
  const empty = {
    formatVersion: 1,
    generator: "Legkora Studio 1.0",
    metadata: {
      id: name.toLowerCase().replace(/[^a-z0-9_]/g, "_"),
      name: name,
      author: "",
      description: "",
      icon: "",
      targetVersions: ["26.4"],
    },
    config: [], variables: [], items: [], blocks: [], recipes: [], scripts: [],
  };
  fs.writeFileSync(getProjectFile(name), JSON.stringify(empty, null, 2), "utf8");
  return { ok: true, json: empty };
});

ipcMain.handle("projects:rename", (event, oldName, newName) => {
  if (!/^[a-zA-Z0-9_\- äöüÄÖÜß]+$/.test(newName)) throw new Error("Ungültiger Name");
  const oldDir = getProjectDir(oldName);
  const newDir = getProjectDir(newName);
  if (!fs.existsSync(oldDir)) throw new Error("Projekt nicht gefunden");
  if (fs.existsSync(newDir)) throw new Error("Ziel existiert bereits");
  fs.renameSync(oldDir, newDir);
  return { ok: true };
});

ipcMain.handle("projects:openFolder", (event, name) => {
  const dir = getProjectDir(name);
  if (fs.existsSync(dir)) shell.openPath(dir);
  return { ok: true };
});

// ---------------------------------------------------------------- IPC: Export / Import

function embedBase64(dir, exported) {
  const embed = (rel) => {
    if (!rel || rel.startsWith("data:")) return rel;
    const p = path.join(dir, rel);
    if (fs.existsSync(p)) {
      return "data:image/png;base64," + fs.readFileSync(p).toString("base64");
    }
    return rel;
  };
  if (exported.metadata?.icon) exported.metadata.icon = embed(exported.metadata.icon);
  if (exported.items) for (const it of exported.items) it.texture = embed(it.texture);
  if (exported.blocks) for (const bl of exported.blocks) bl.texture = embed(bl.texture);
  if (exported.sounds) {
    for (const s of exported.sounds) {
      if (!s.file || s.file.startsWith("data:")) continue;
      const p = path.join(dir, s.file);
      if (fs.existsSync(p)) {
        s.file = "data:audio/ogg;base64," + fs.readFileSync(p).toString("base64");
      }
    }
  }
  exported.exported = true;
  exported.exportedAt = new Date().toISOString();
  return exported;
}

ipcMain.handle("projects:export", async (event, name, json) => {
  const dir = getProjectDir(name);
  const exported = embedBase64(dir, JSON.parse(JSON.stringify(json)));

  const result = await dialog.showSaveDialog(mainWindow, {
    title: "Legkora-Projekt exportieren",
    defaultPath: name + ".legkora",
    filters: [{ name: "Legkora-Projekt", extensions: ["legkora"] }],
  });
  if (result.canceled) return { ok: false };
  fs.writeFileSync(result.filePath, JSON.stringify(exported, null, 2), "utf8");
  return { ok: true, file: result.filePath };
});

ipcMain.handle("projects:import", async () => {
  const result = await dialog.showOpenDialog(mainWindow, {
    title: "Legkora-Projekt importieren",
    filters: [{ name: "Legkora-Projekt", extensions: ["legkora"] }],
    properties: ["openFile"],
  });
  if (result.canceled) return null;

  const json = JSON.parse(fs.readFileSync(result.filePaths[0], "utf8"));
  const name = json.metadata?.id || "imported";
  const dir = getProjectDir(name);
  fs.mkdirSync(path.join(dir, "textures", "items"), { recursive: true });
  fs.mkdirSync(path.join(dir, "textures", "blocks"), { recursive: true });

  if (json.metadata?.icon?.startsWith("data:image/png;base64,")) {
    const base64 = json.metadata.icon.replace(/^data:image\/png;base64,/, "");
    fs.writeFileSync(path.join(dir, "icon.png"), Buffer.from(base64, "base64"));
    json.metadata.icon = "icon.png";
  }
  const extract = (relPrefix, obj) => {
    if (obj.texture?.startsWith("data:image/png;base64,")) {
      const base64 = obj.texture.replace(/^data:image\/png;base64,/, "");
      const rel = relPrefix + obj.id + ".png";
      fs.writeFileSync(path.join(dir, rel), Buffer.from(base64, "base64"));
      obj.texture = rel;
    }
  };
  if (json.items) for (const item of json.items) extract("textures/items/", item);
  if (json.blocks) for (const block of json.blocks) extract("textures/blocks/", block);

  delete json.exported;
  delete json.exportedAt;
  fs.writeFileSync(path.join(dir, "project.legkora"), JSON.stringify(json, null, 2), "utf8");
  return { name, json };
});

// ---------------------------------------------------------------- IPC: Texturen

ipcMain.handle("textures:save", (event, projectName, kind, id, dataUrl) => {
  const dir = getProjectDir(projectName);
  let filePath;
  if (kind === "icon") {
    filePath = path.join(dir, "icon.png");
  } else if (kind === "item") {
    filePath = path.join(dir, "textures", "items", id + ".png");
  } else if (kind === "block") {
    filePath = path.join(dir, "textures", "blocks", id + ".png");
  } else {
    throw new Error("Unbekannter Typ: " + kind);
  }
  const base64 = dataUrl.replace(/^data:image\/png;base64,/, "");
  fs.mkdirSync(path.dirname(filePath), { recursive: true });
  fs.writeFileSync(filePath, Buffer.from(base64, "base64"));
  const rel = path.relative(dir, filePath).replace(/\\/g, "/");
  return { ok: true, path: rel };
});

// Eigene PNG-Datei per Dateiauswahl wählen und ins Projekt kopieren
ipcMain.handle("textures:pick", async (event, projectName, kind) => {
  const result = await dialog.showOpenDialog(mainWindow, {
    title: "PNG auswählen",
    filters: [{ name: "PNG-Bild", extensions: ["png"] }],
    properties: ["openFile"],
  });
  if (result.canceled || !result.filePaths[0]) return { ok: false };
  const src = result.filePaths[0];
  const dir = getProjectDir(projectName);
  const sub = kind === "item" ? "items" : "blocks";
  const base = path.basename(src).replace(/[^A-Za-z0-9_-]/g, "_");
  const dest = path.join(dir, "textures", sub, base);
  fs.mkdirSync(path.dirname(dest), { recursive: true });
  fs.copyFileSync(src, dest);
  const rel = path.relative(dir, dest).replace(/\\/g, "/");
  return { ok: true, path: rel };
});

// Eigene Sound-Datei wählen und automatisch ins OGG-Format für Minecraft wandeln
ipcMain.handle("sounds:pick", async (event, projectName) => {
  try {
    return await pickSoundImpl(projectName);
  } catch (e) {
    return { ok: false, error: String(e && e.message ? e.message : e) };
  }
});

async function pickSoundImpl(projectName) {
  const result = await dialog.showOpenDialog(mainWindow, {
    title: "Sound auswählen (wird automatisch in OGG umgewandelt)",
    filters: [{ name: "Audio-Dateien", extensions: ["mp3", "wav", "ogg", "m4a", "aac", "flac", "wma", "opus", "webm", "aiff"] }],
    properties: ["openFile"],
  });
  if (result.canceled || !result.filePaths[0]) return { ok: false };
  const src = result.filePaths[0];
  const dir = getProjectDir(projectName);

  // ffmpeg (im App-Paket, ggf. entpackt aus asar)
  let ffmpegPath;
  try {
    ffmpegPath = require("ffmpeg-static");
  } catch {
    ffmpegPath = null;
  }
  if (ffmpegPath && ffmpegPath.includes("app.asar")) {
    const unpacked = ffmpegPath.replace("app.asar", "app.asar.unpacked");
    if (fs.existsSync(unpacked)) ffmpegPath = unpacked;
  }
  if (!ffmpegPath || !fs.existsSync(ffmpegPath)) {
    return { ok: false, error: "ffmpeg fehlt" };
  }

  const base = path.basename(src, path.extname(src)).replace(/[^A-Za-z0-9_-]/g, "_");
  const dest = path.join(dir, "sounds", base + ".ogg");
  fs.mkdirSync(path.dirname(dest), { recursive: true });

  if (path.extname(src).toLowerCase() === ".ogg") {
    // Bereits OGG: direkt kopieren
    fs.copyFileSync(src, dest);
  } else {
    // In OGG (Vorbis) umwandeln – Minecraft-kompatibel
    const proc = spawn(ffmpegPath, ["-y", "-i", src, "-vn", "-acodec", "libvorbis", "-qscale:a", "6", dest], {
      windowsHide: true,
    });
    const code = await new Promise((resolve) => proc.on("close", resolve));
    if (code !== 0 || !fs.existsSync(dest)) {
      return { ok: false, error: "Konvertierung fehlgeschlagen" };
    }
  }
  const duration = await getAudioDuration(ffmpegPath, src);
  const rel = path.relative(dir, dest).replace(/\\/g, "/");
  return { ok: true, path: rel, duration };
}

// Dauer einer Audiodatei aus der ffmpeg-Ausgabe lesen (Sekunden, gerundet)
function getAudioDuration(ffmpegPath, src) {
  return new Promise((resolve) => {
    const proc = spawn(ffmpegPath, ["-i", src], { windowsHide: true });
    let err = "";
    proc.stderr.on("data", (d) => { err += d.toString(); });
    proc.on("close", () => {
      const m = err.match(/Duration:\s*(\d+):(\d+):(\d+(?:\.\d+)?)/);
      if (!m) return resolve(null);
      resolve(Math.round(parseInt(m[1]) * 3600 + parseInt(m[2]) * 60 + parseFloat(m[3])));
    });
    proc.on("error", () => resolve(null));
  });
}

ipcMain.handle("textures:load", (event, projectName, relPath) => {
  if (relPath.startsWith("data:")) return relPath;
  const p = path.join(getProjectDir(projectName), relPath);
  if (!fs.existsSync(p)) return null;
  return "data:image/png;base64," + fs.readFileSync(p).toString("base64");
});

ipcMain.handle("textures:delete", (event, projectName, relPath) => {
  if (relPath.startsWith("data:")) return { ok: false };
  const p = path.join(getProjectDir(projectName), relPath);
  if (fs.existsSync(p)) fs.unlinkSync(p);
  return { ok: true };
});

ipcMain.handle("textures:hasIcon", (event, projectName) => {
  return fs.existsSync(path.join(getProjectDir(projectName), "icon.png"));
});

// ---------------------------------------------------------------- IPC: Vanilla-Assets

function getMinecraftAssetsRoot() {
  return path.join(__dirname, "..", "assets", "minecraft");
}

// Index: Anzeige-Name -> tatsächliche Datei.
// - Animations-Reihen (compass_00..compass_31) werden zu EINEM Eintrag ("compass")
//   mit dem ersten Frame zusammengefasst (im Spiel gibt es nur ein Item).
// - Blöcke ohne eigene Basis-Textur (crafting_table, furnace, ...) nutzen ihre
//   Front-Textur (crafting_table_front) als Bild.
const _texIndexCache = {};
function textureIndex(kind) {
  if (_texIndexCache[kind]) return _texIndexCache[kind];
  const dir = path.join(getMinecraftAssetsRoot(), "textures", kind === "block" ? "block" : "item");
  const index = {};
  if (!fs.existsSync(dir)) { _texIndexCache[kind] = index; return index; }
  const files = fs.readdirSync(dir).filter(f => f.endsWith(".png"));
  const set = new Set(files);
  for (const file of files) {
    let name = file.replace(/\.png$/, "");
    // Animations-Frames: nur erster Frame, unter Basis-Name
    const frameMatch = name.match(/^(.+)_(\d{2})$/);
    if (frameMatch) {
      const base = frameMatch[1];
      if (frameMatch[2] === "00" && !set.has(base + ".png")) {
        index[base] = file;
      }
      continue; // alle Frames nicht einzeln listen
    }
    if (!index[name]) index[name] = file;
  }
  // Blöcke ohne Basis-Textur: Front-Textur als Bild verwenden
  for (const file of files) {
    const name = file.replace(/\.png$/, "");
    const front = name.match(/^(.+)_front(_on)?$/);
    if (front && !index[front[1]]) index[front[1]] = file;
  }
  _texIndexCache[kind] = index;
  return index;
}

ipcMain.handle("assets:list", (event, kind) => {
  return Object.keys(textureIndex(kind)).sort();
});

ipcMain.handle("assets:read", (event, kind, name) => {
  const index = textureIndex(kind);
  const file = index[name];
  if (!file) return null;
  const p = path.join(getMinecraftAssetsRoot(), "textures", kind === "block" ? "block" : "item", file);
  return "data:image/png;base64," + fs.readFileSync(p).toString("base64");
});

ipcMain.handle("assets:readGui", (event, name) => {
  const p = path.join(getMinecraftAssetsRoot(), "gui", name + ".png");
  if (!fs.existsSync(p)) return null;
  return "data:image/png;base64," + fs.readFileSync(p).toString("base64");
});

ipcMain.handle("assets:readLang", (event, lang) => {
  const file = lang === "de"
    ? path.join(getMinecraftAssetsRoot(), "lang", "de_de.json")
    : path.join(getMinecraftAssetsRoot(), "lang", "en_us.json");
  if (!fs.existsSync(file)) return {};
  try { return JSON.parse(fs.readFileSync(file, "utf8")); } catch (e) { return {}; }
});

// ---------------------------------------------------------------- IPC: App

ipcMain.handle("app:info", () => ({
  version: app.getVersion(),
  projectRoot: getProjectsRoot(),
  backupRoot: getBackupRoot(),
  platform: process.platform,
}));

// ---------------------------------------------------------------- Auto-Updater

function setupUpdater() {
  if (!app.isPackaged) return;
  try {
    const { autoUpdater } = require("electron-updater");
    autoUpdater.autoDownload = true;
    setTimeout(() => autoUpdater.checkForUpdates().catch(() => {}), 3000);
    autoUpdater.on("update-available", (info) => {
      dialog.showMessageBox(mainWindow, {
        type: "info",
        title: "Update verfügbar",
        message: `Ein Update (${info.version}) wird heruntergeladen.`,
      });
    });
    autoUpdater.on("update-downloaded", () => {
      dialog.showMessageBox(mainWindow, {
        type: "info",
        title: "Update bereit",
        message: "Das Update wurde geladen. Jetzt neu starten, um es zu installieren?",
        buttons: ["Jetzt neu starten", "Später"],
      }).then(({ response }) => {
        if (response === 0) autoUpdater.quitAndInstall();
      });
    });
  } catch (e) { /* electron-updater nur im gepackten Build */ }
}

// ---------------------------------------------------------------- Datei-Assoziation / Single Instance

function fileFromArgv(argv) {
  const arg = argv.find(a => a.toLowerCase().endsWith(".legkora"));
  return arg || null;
}

const gotLock = app.requestSingleInstanceLock();
if (!gotLock) {
  app.quit();
} else {
  app.on("second-instance", (event, argv) => {
    const file = fileFromArgv(argv);
    if (file && mainWindow) mainWindow.webContents.send("legkora:open-file", file);
    if (mainWindow) {
      if (mainWindow.isMinimized()) mainWindow.restore();
      mainWindow.focus();
    }
  });

  app.on("open-file", (event, filePath) => {
    event.preventDefault();
    if (mainWindow && filePath.toLowerCase().endsWith(".legkora")) {
      mainWindow.webContents.send("legkora:open-file", filePath);
    }
  });

  app.whenReady().then(() => {
    ensureRoots();
    ensureExampleExtension();
    loadExtensions();
    createWindow();
    setupUpdater();
  });

  app.on("window-all-closed", () => {
    app.quit(); // Windows-typisch
  });
}
