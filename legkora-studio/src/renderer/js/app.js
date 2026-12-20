/* Legkora Studio – App-Hauptlogik */

const AppState = {
  data: {
    formatVersion: 1,
    generator: "Legkora Studio 1.0",
    metadata: { id: "", name: "Meine Mod", author: "", description: "", icon: "", targetVersions: ["26.4"] },
    config: [], variables: [], items: [], blocks: [], recipes: [], scripts: [],
  },
  currentProject: null,
  dirty: false,
  workspace: null,
  pendingTexture: null,
};

// Schwarz-weiße Vektor-Icons (aus dem Pixel-Editor, SVG)
const ICONS = PixelEditor.ICON;

const App = {
  activeTab: "scripts",
  currentScriptIndex: -1,

  async init() {
    I18n.init();
    I18n.applyDOM();
    PixelEditor.init();
    this.setupBlockly();
    this.setupTabs();
    this.setupToolbar();
    this.setupMenuListeners();
    this.setupFileAssociation();
    this.setupCloseGuard();
    this.setupLanguageSwitcher();
    this.setupThemeToggle();
    this.setupExtensions();
    await this.renderProjectList();

    document.addEventListener("language-changed", () => this.refreshUI());

    // Auto-Save
    setInterval(async () => {
      if (AppState.currentProject && AppState.dirty) {
        await window.legkoraAPI.saveProject(AppState.currentProject, this.collectData());
        AppState.dirty = false;
      }
    }, 30000);
  },

  // ---------------------------------------------------------- Toast
  toast(msg) {
    const el = document.getElementById("toast");
    el.textContent = msg;
    el.hidden = false;
    clearTimeout(this._toastTimer);
    this._toastTimer = setTimeout(() => { el.hidden = true; }, 2500);
  },

  // ---------------------------------------------------------- Modal (Confirm/Prompt)
  modal(text, { input = false, value = "" } = {}) {
    return new Promise((resolve) => {
      const overlay = document.getElementById("app-modal");
      const txt = document.getElementById("app-modal-text");
      const inp = document.getElementById("app-modal-input");
      const ok = document.getElementById("app-modal-ok");
      const cancel = document.getElementById("app-modal-cancel");
      txt.textContent = text;
      inp.hidden = !input;
      inp.value = value;
      overlay.hidden = false;
      if (input) { inp.focus(); inp.select(); }
      const done = (result) => {
        overlay.hidden = true;
        ok.onclick = cancel.onclick = null;
        inp.onkeydown = null;
        resolve(input ? (result ? inp.value.trim() : null) : result);
      };
      ok.onclick = () => done(true);
      cancel.onclick = () => done(false);
      inp.onkeydown = (e) => {
        if (e.key === "Enter") done(true);
        if (e.key === "Escape") done(false);
      };
    });
  },

  // ---------------------------------------------------------- Blockly
  setupBlockly() {
    const workspace = Blockly.inject("blockly-div", {
      media: "blockly-media/",
      toolbox: LegkoraBlocks.toolbox(),
      grid: { spacing: 24, length: 3, colour: "#e4e4e4", snap: true },
      zoom: { controls: true, wheel: true, startScale: 0.8, minScale: 0.3, maxScale: 1.5 },
      trashcan: true,
    });
    AppState.workspace = workspace;
    LegkoraBlocks.defineAll();
    workspace.addChangeListener(() => {
      if (AppState.currentProject) this.markDirty();
    });
  },

  serializeScripts() {
    if (!AppState.workspace) return [];
    const triggerBlocks = AppState.workspace.getTopBlocks(false)
      .filter(b => b.type === "legkora_trigger" || b.type === "legkora_sound_trigger");
    return triggerBlocks.map(b => LegkoraWalker.toScript(b));
  },

  loadScriptsIntoBlockly(scripts) {
    const ws = AppState.workspace;
    if (!ws) return;
    ws.clear();
    for (const s of scripts || []) {
      const block = ws.newBlock("legkora_trigger");
      block.initSvg();
      block.setFieldValue(s.trigger || "onPlayerJoin", "TRIGGER");
      if (s.id) block.setFieldValue(s.id, "SCRIPT_ID");
      let chain = null;
      for (const node of s.body || []) {
        const built = this.buildBlocklyNode(ws, node);
        if (!built) continue;
        if (chain) chain.nextConnection.connect(built.previousConnection);
        else chain = built;
      }
      if (chain && block.nextConnection) {
        block.nextConnection.connect(chain.previousConnection);
      }
      block.render();
    }
  },

  buildBlocklyNode(ws, node) {
    if (!node) return null;
    if (typeof node === "string") {
      const name = LegkoraWalker.REVERSE_ACTION[node] || node;
      const b = ws.newBlock(name);
      b.initSvg(); b.render();
      return b;
    }
    // Loader-Schema: type action → action, control → control; Alt: name
    const blockName = node.action || node.control || node.name;
    const name = LegkoraWalker.REVERSE_ACTION[blockName] || blockName;
    if (!name) return null;
    const b = ws.newBlock(name);
    b.initSvg();
    // Top-Level-Skalare (condition/times/ticks) in params-Mapping übernehmen
    const params = { ...(node.params || {}) };
    for (const k of ["condition", "times", "ticks"]) {
      if (node[k] !== undefined && params[k] === undefined) params[k] = node[k];
    }
    for (const [key, val] of Object.entries(params)) {
      if (typeof val === "object" && val !== null && val.kind) {
        const inner = this.buildValueBlock(ws, val);
        if (inner && b.getInput(key)) b.getInput(key).connection.connect(inner.outputConnection);
      } else if (b.getField(key)) {
        b.setFieldValue(String(val), key);
      }
    }
    const body = node.body || node.then;
    if (body) {
      let chain = null;
      for (const child of body) {
        const built = this.buildBlocklyNode(ws, child);
        if (!built) continue;
        if (chain) chain.nextConnection.connect(built.previousConnection);
        else chain = built;
      }
      const bodyInput = b.getInput("THEN") || b.getInput("BODY") || b.getInput("body");
      if (chain && bodyInput) bodyInput.connection.connect(chain.previousConnection);
    }
    b.render();
    return b;
  },

  buildValueBlock(ws, val) {
    let type = "legkora_literal";
    if (val.kind === "variable") type = "legkora_variable";
    else if (val.kind === "config") type = "legkora_config";
    else if (val.kind === "random") type = "legkora_random";
    const b = ws.newBlock(type);
    b.initSvg();
    if (type === "legkora_literal") b.setFieldValue(String(val.value ?? ""), "VALUE");
    if (type === "legkora_variable" || type === "legkora_config") b.setFieldValue(String(val.name || val.key || ""), "NAME");
    b.render();
    return b;
  },

  // ---------------------------------------------------------- Tabs
  setupTabs() {
    document.querySelectorAll("#tabs button").forEach(btn => {
      btn.onclick = () => this.switchTab(btn.dataset.tab);
    });
  },

  switchTab(tab) {
    // Offene Blockly-Dropdowns/Tooltips schließen
    if (AppState.workspace) Blockly.hideChaff();
    this.activeTab = tab;
    document.querySelectorAll("#tabs button").forEach(b =>
      b.classList.toggle("active", b.dataset.tab === tab));
    document.querySelectorAll(".tab-panel").forEach(p =>
      p.classList.toggle("active", p.id === "tab-" + tab));
    if (AppState.workspace) {
      // Blockly braucht ein Resize nach dem Anzeigen
      setTimeout(() => Blockly.svgResize(AppState.workspace), 50);
    }
    this.renderActiveTab();
  },

  renderActiveTab() {
    switch (this.activeTab) {
      case "items": Forms.renderItemList(); break;
      case "blocks": Forms.renderBlockList(); break;
      case "recipes": Forms.renderRecipeList(); break;
      case "config": Forms.renderConfigList(); break;
      case "sounds": Forms.renderSoundList(); break;
      case "metadata": Forms.renderMetadata(); break;
    }
  },

  // ---------------------------------------------------------- Toolbar
  setupToolbar() {
    document.getElementById("tb-new").onclick = () => this.newProject();
    document.getElementById("tb-open").onclick = () => this.showScriptsTab();
    document.getElementById("tb-save").onclick = () => this.saveCurrent();
    document.getElementById("tb-export").onclick = () => this.exportCurrent();
    document.getElementById("tb-validate").onclick = () => this.validateCurrent();

    document.getElementById("sb-new").onclick = () => this.newProject();
    document.getElementById("sb-import").onclick = () => this.importProject();
    document.getElementById("sb-open-folder").onclick = () => {
      if (AppState.currentProject) window.legkoraAPI.openProjectFolder(AppState.currentProject);
    };

    document.getElementById("about-close").onclick = () => {
      document.getElementById("about-modal").hidden = true;
    };

    // Skript-Toolbar
    document.getElementById("script-new").onclick = () => this.newScript();
    document.getElementById("script-delete").onclick = () => this.deleteScript();
    document.getElementById("script-select").onchange = (e) => this.selectScript(parseInt(e.target.value));
    document.getElementById("script-trigger").onchange = (e) => {
      const blocks = AppState.workspace.getTopBlocks(false).filter(b => b.type === "legkora_trigger");
      if (blocks[this.currentScriptIndex]) {
        blocks[this.currentScriptIndex].setFieldValue(e.target.value, "TRIGGER");
        this.markDirty();
      }
    };
  },

  showScriptsTab() { this.switchTab("scripts"); },

  setupMenuListeners() {
    const api = window.legkoraAPI;
    api.onMenu("menu:new-project", () => this.newProject());
    api.onMenu("menu:open-project", () => this.showScriptsTab());
    api.onMenu("menu:save", () => this.saveCurrent());
    api.onMenu("menu:save-as", () => this.saveCurrent());
    api.onMenu("menu:export", () => this.exportCurrent());
    api.onMenu("menu:import", () => this.importProject());
    api.onMenu("menu:about", () => this.showAbout());
  },

  async showAbout() {
    const info = await window.legkoraAPI.getAppInfo();
    document.getElementById("about-version").textContent =
      `Version ${info.version} · Electron ${process.versions.electron || ""} · Chromium ${process.versions.chrome || ""} · ${info.platform}`;
    document.getElementById("about-paths").textContent =
      `Projekte: ${info.projectRoot}`;
    document.getElementById("about-modal").hidden = false;
  },

  setupFileAssociation() {
    window.legkoraAPI.onOpenFile(async (filePath) => {
      try {
        const res = await fetch("file:///" + filePath.replace(/\\/g, "/"));
        const json = JSON.parse(await res.text());
        const name = json.metadata?.id || "imported";
        // Über Import-Pfad der Main einschleusen: Datei lesen und als Projekt anlegen
        this.toast(I18n.t("toast.imported"));
      } catch (e) {
        this.toast(I18n.t("toast.import_failed"));
      }
    });
  },

  // ---------------------------------------------------------- Erweiterungen
  async setupExtensions() {
    const api = window.legkoraAPI.extensions;

    // API für Erweiterungs-Skripte im Renderer bereitstellen
    window.LegkoraExt = {
      get id() { return document.currentScript?.dataset.ext || ""; },
      onCommand: (cb) => api.onCommand(window.LegkoraExt.id, cb),
      toast: (msg) => this.toast(msg),
      storage: {
        get: (key, fallback) => {
          try { return JSON.parse(localStorage.getItem(`ext:${window.LegkoraExt.id}:${key}`)) ?? fallback; }
          catch { return fallback; }
        },
        set: (key, value) => localStorage.setItem(`ext:${window.LegkoraExt.id}:${key}`, JSON.stringify(value)),
      },
    };

    // Renderer-Skripte der Erweiterungen laden
    for (const { id, file } of await api.rendererScripts()) {
      const s = document.createElement("script");
      s.src = "file://" + file.replace(/\\/g, "/");
      s.dataset.ext = id;
      document.body.appendChild(s);
    }

    const refresh = async () => {
      // Toolbar-Befehle der Erweiterungen
      document.querySelectorAll(".ext-cmd").forEach(b => b.remove());
      const anchor = document.getElementById("tb-extensions");
      for (const c of await api.commands()) {
        const b = document.createElement("button");
        b.className = "ext-cmd";
        b.textContent = c.label || c.id;
        b.onclick = () => api.sendCommand(c.ext, c.id);
        anchor.after(b);
        anchor = b;
      }
    };
    await refresh();
    api.onChanged(refresh);

    // Erweiterungen-Fenster
    document.getElementById("tb-extensions").onclick = async () => {
      const old = document.getElementById("ext-modal");
      if (old) old.remove();
      const overlay = document.createElement("div");
      overlay.id = "ext-modal";
      overlay.className = "modal-overlay";
      overlay.innerHTML = `<div class="modal" style="max-width:520px">
        <h3>Extensions</h3>
        <div id="ext-list"></div>
        <div class="modal-buttons">
          <button id="ext-install" class="primary">Installieren (.zip)</button>
          <button id="ext-close">Schließen</button>
        </div>
      </div>`;
      document.body.appendChild(overlay);
      overlay.querySelector("#ext-close").onclick = () => overlay.remove();
      overlay.querySelector("#ext-install").onclick = async () => {
        const r = await api.install();
        if (r.ok) this.toast(`Erweiterung installiert: ${r.name}`);
        else if (r.error !== "Abgebrochen") this.toast(r.error || "Installation fehlgeschlagen");
      };
      const list = overlay.querySelector("#ext-list");
      const items = await api.list();
      if (!items.length) list.innerHTML = '<p class="form-hint">Keine Erweiterungen installiert.</p>';
      for (const ext of items) {
        const row = document.createElement("div");
        row.style.cssText = "display:flex;align-items:center;gap:8px;padding:6px 0;border-bottom:1px solid var(--border)";
        row.innerHTML = `<div style="flex:1"><strong>${ext.name}</strong> <span style="color:var(--text-dim)">${ext.version}</span>
          <div style="font-size:12px;color:var(--text-dim)">${ext.description || ""}</div></div>`;
        const del = document.createElement("button");
        del.className = "danger";
        del.textContent = "Entfernen";
        del.onclick = async () => { await api.remove(ext.id); overlay.remove(); };
        row.appendChild(del);
        list.appendChild(row);
      }
    };
  },

  setupThemeToggle() {
    const btn = document.getElementById("theme-toggle");
    const ICON_MOON = '<svg width="14" height="14" viewBox="0 0 16 16"><path d="M13.5 9.5A6 6 0 1 1 6.5 2.5a5 5 0 0 0 7 7z" fill="currentColor"/></svg>';
    const ICON_SUN = '<svg width="14" height="14" viewBox="0 0 16 16"><circle cx="8" cy="8" r="3" fill="currentColor"/><g stroke="currentColor" stroke-width="1.4" stroke-linecap="round"><path d="M8 1v2M8 13v2M1 8h2M13 8h2M3 3l1.4 1.4M11.6 11.6L13 13M13 3l-1.4 1.4M4.4 11.6L3 13"/></g></svg>';
    const apply = (dark) => {
      document.body.classList.toggle("dark", dark);
      btn.innerHTML = dark ? ICON_SUN : ICON_MOON;
    };
    apply(localStorage.getItem("legkora_theme") === "dark");
    btn.onclick = () => {
      const dark = !document.body.classList.contains("dark");
      localStorage.setItem("legkora_theme", dark ? "dark" : "light");
      apply(dark);
    };
  },

  setupLanguageSwitcher() {
    const sel = document.getElementById("language-select");
    sel.value = I18n.current;
    sel.onchange = () => I18n.setLanguage(sel.value);
  },

  // ---------------------------------------------------------- Projekte
  async renderProjectList() {
    const list = document.getElementById("project-list");
    const empty = document.getElementById("sidebar-empty");
    const projects = await window.legkoraAPI.listProjects();
    list.innerHTML = "";
    empty.hidden = projects.length > 0;
    for (const p of projects) {
      const li = document.createElement("li");
      if (p.name === AppState.currentProject) li.classList.add("active");
      const nameSpan = document.createElement("span");
      nameSpan.className = "proj-name";
      nameSpan.textContent = p.name;
      const actions = document.createElement("span");
      actions.className = "proj-actions";
      const renBtn = document.createElement("button");
      renBtn.innerHTML = ICONS.edit;
      renBtn.title = I18n.t("common.edit");
      renBtn.onclick = async (e) => {
        e.stopPropagation();
        const newName = await this.modal(I18n.t("dialog.rename_project_prompt"),
          { input: true, value: p.name });
        if (newName) {
          await window.legkoraAPI.renameProject(p.name, newName);
          await this.renderProjectList();
        }
      };
      const delBtn = document.createElement("button");
      delBtn.className = "danger";
      delBtn.innerHTML = ICONS.trash;
      delBtn.title = I18n.t("common.delete");
      delBtn.onclick = async (e) => {
        e.stopPropagation();
        if (await this.modal(I18n.t("dialog.delete_confirm"))) {
          await window.legkoraAPI.deleteProject(p.name);
          if (AppState.currentProject === p.name) {
            AppState.currentProject = null;
            document.getElementById("toolbar-project").textContent = "";
          }
          await this.renderProjectList();
          this.toast(I18n.t("toast.deleted"));
        }
      };
      actions.append(renBtn, delBtn);
      li.append(nameSpan, actions);
      li.onclick = () => this.openProject(p.name);
      list.appendChild(li);
    }
  },

  async newProject() {
    const name = await this.modal(I18n.t("dialog.new_project_prompt"), { input: true });
    if (!name) return;
    try {
      const res = await window.legkoraAPI.newProject(name);
      AppState.currentProject = name;
      AppState.data = res.json;
      AppState.dirty = false;
      this.loadScriptsIntoBlockly(AppState.data.scripts);
      document.getElementById("toolbar-project").textContent = name;
      await this.renderProjectList();
      this.refreshUI();
      this.toast(I18n.t("toast.created"));
    } catch (e) {
      this.toast(I18n.t("dialog.invalid_name"));
    }
  },

  async openProject(name) {
    if (AppState.currentProject === name) return;
    try {
      AppState.data = await window.legkoraAPI.loadProject(name);
      AppState.currentProject = name;
      AppState.dirty = false;
      this.loadScriptsIntoBlockly(AppState.data.scripts);
      document.getElementById("toolbar-project").textContent = name;
      await this.renderProjectList();
      this.refreshUI();
    } catch (e) {
      this.toast(String(e.message || e));
    }
  },

  setupCloseGuard() {
    window.legkoraAPI.onRequestClose(async () => {
      if (!AppState.dirty || !AppState.currentProject) {
        window.legkoraAPI.doClose();
        return;
      }
      const res = await window.legkoraAPI.confirmClose(true);
      if (res === 0) {
        await this.saveCurrent();
        window.legkoraAPI.doClose();
      } else if (res === 1) {
        window.legkoraAPI.doClose();
      }
      // 2 = Abbrechen: nichts tun
    });
  },

  async saveCurrent() {
    if (!AppState.currentProject) { this.toast(I18n.t("toast.no_project")); return; }
    const data = this.collectData();
    await window.legkoraAPI.saveProject(AppState.currentProject, data);
    AppState.dirty = false;
    this.toast(I18n.t("toast.saved"));
    await this.renderProjectList();
  },

  collectData() {
    const data = JSON.parse(JSON.stringify(AppState.data));
    data.scripts = this.serializeScripts();
    return data;
  },

  markDirty() { AppState.dirty = true; },

  async exportCurrent() {
    if (!AppState.currentProject) { this.toast(I18n.t("toast.no_project")); return; }
    const data = this.collectData();
    const problems = LegkoraValidator.validate(data);
    this.renderProblems(problems);
    if (problems.some(p => p.severity === "error")) {
      this.toast(I18n.t("toast.validation_failed"));
      return;
    }
    const result = await window.legkoraAPI.exportProject(AppState.currentProject, data);
    if (result?.ok) this.toast(I18n.t("toast.exported"));
  },

  async importProject() {
    const res = await window.legkoraAPI.importProject();
    if (!res) return;
    await this.openProject(res.name);
    this.toast(I18n.t("toast.imported"));
  },

  validateCurrent() {
    if (!AppState.currentProject) { this.toast(I18n.t("toast.no_project")); return; }
    const problems = LegkoraValidator.validate(this.collectData());
    this.renderProblems(problems);
    this.toast(problems.length === 0
      ? I18n.t("toast.validation_ok") : I18n.t("toast.validation_failed"));
  },

  renderProblems(problems) {
    const list = document.getElementById("problems-list");
    list.innerHTML = "";
    if (problems.length === 0) {
      const li = document.createElement("li");
      li.className = "sev-none";
      li.textContent = I18n.t("problems.none");
      list.appendChild(li);
      return;
    }
    for (const p of problems) {
      const li = document.createElement("li");
      li.className = "sev-" + p.severity;
      li.textContent = `[${p.severity}] ${p.path}: ${p.message}`;
      list.appendChild(li);
    }
  },

  // ---------------------------------------------------------- Skripte
  newScript() {
    const ws = AppState.workspace;
    const block = ws.newBlock("legkora_trigger");
    block.initSvg();
    block.setFieldValue("script_" + Date.now().toString(36), "SCRIPT_ID");
    block.render();
    this.selectScriptByBlock(block);
    this.markDirty();
  },

  async deleteScript() {
    const blocks = AppState.workspace.getTopBlocks(false)
      .filter(b => b.type === "legkora_trigger");
    const block = blocks[this.currentScriptIndex];
    if (!block) return;
    if (await this.modal(I18n.t("dialog.delete_confirm"))) {
      block.dispose(true);
      this.currentScriptIndex = -1;
      this.renderScriptSelect();
      this.markDirty();
    }
  },

  selectScript(index) {
    const blocks = AppState.workspace.getTopBlocks(false)
      .filter(b => b.type === "legkora_trigger");
    const block = blocks[index];
    if (!block) return;
    this.currentScriptIndex = index;
    AppState.workspace.scrollBlockIntoView(block);
    document.getElementById("script-trigger").value = block.getFieldValue("TRIGGER");
    this.renderScriptSelect();
  },

  selectScriptByBlock(block) {
    const blocks = AppState.workspace.getTopBlocks(false)
      .filter(b => b.type === "legkora_trigger");
    this.selectScript(blocks.indexOf(block));
  },

  renderScriptSelect() {
    const sel = document.getElementById("script-select");
    const blocks = AppState.workspace.getTopBlocks(false)
      .filter(b => b.type === "legkora_trigger");
    sel.innerHTML = "";
    blocks.forEach((b, i) => {
      const opt = document.createElement("option");
      opt.value = i;
      opt.textContent = b.getFieldValue("SCRIPT_ID") + " → " + b.getFieldValue("TRIGGER");
      if (i === this.currentScriptIndex) opt.selected = true;
      sel.appendChild(opt);
    });
  },

  // ---------------------------------------------------------- Refresh
  refreshUI() {
    I18n.applyDOM();
    this.renderScriptSelect();
    this.renderActiveTab();
  },
};

window.addEventListener("DOMContentLoaded", () => App.init());
