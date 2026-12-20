/* Legkora Studio - Formulare für Items, Blöcke, Rezepte, Config, Metadaten */

// Schwarz-weißes SVG: Vergrößerungssuche (Vanilla-Item wählen)
const ICONS_VANILLA = '<svg width="14" height="14" viewBox="0 0 16 16"><circle cx="7" cy="7" r="4.5" fill="none" stroke="currentColor" stroke-width="1.5"/><path d="M10.5 10.5L14 14" stroke="currentColor" stroke-width="1.5"/></svg>';

const Forms = {
  el(id) { return document.getElementById(id); },

  // Ergebnis eines Rezepts normalisieren (String oder Objekt {item,count})
  getRecipeResult(recipe) {
    if (!recipe) return { item: null, count: 1 };
    if (typeof recipe.result === "string") return { item: recipe.result, count: recipe.count ?? 1 };
    if (recipe.result && typeof recipe.result === "object") {
      return { item: recipe.result.item ?? recipe.result.id ?? null, count: recipe.result.count ?? recipe.count ?? 1 };
    }
    return { item: null, count: 1 };
  },

  esc(s) {
    return String(s ?? "").replace(/[&<>"']/g,
      c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
  },

  // ---------- Hilfe-Button mit Erklärung (schlicht, kein KI-Stil)
  addHelp(formCard, helpKey) {
    const btn = document.createElement("button");
    btn.type = "button";
    btn.className = "form-help-toggle";
    btn.textContent = I18n.t("help.button");
    btn.onclick = () => {
      const existing = formCard.querySelector(".form-help");
      if (existing) { existing.remove(); return; }
      const div = document.createElement("div");
      div.className = "form-help";
      div.innerHTML = I18n.t(helpKey);
      formCard.querySelector("h3").after(div);
    };
    formCard.querySelector("h3").after(btn);
  },

  // ---------- Vanilla-Textur-Vorlagen (Minecraft-Resource-Pack)

  // Animierte Texturen (z. B. Kompass) auf den ersten Frame zuschneiden,
  // damit die Vorlage stabil bleibt (im Spiel gibt es nur ein Item).
  cropFirstFrame(dataUrl) {
    return new Promise((resolve) => {
      const img = new Image();
      img.onload = () => {
        const w = img.width, h = img.height;
        if (h <= w) { resolve(dataUrl); return; }   // nicht animiert
        const frames = Math.floor(h / w);
        if (frames < 2 || w % 16 !== 0) { resolve(dataUrl); return; }
        const canvas = document.createElement("canvas");
        canvas.width = w; canvas.height = w;
        const ctx = canvas.getContext("2d");
        ctx.imageSmoothingEnabled = false;
        ctx.drawImage(img, 0, 0, w, w, 0, 0, w, w);  // erster Frame
        resolve(canvas.toDataURL("image/png"));
      };
      img.onerror = () => resolve(dataUrl);
      img.src = dataUrl;
    });
  },

  // Items/Blöcke anderer importierter Legkora-Projekte
  async collectOtherProjectEntries() {
    const out = [];
    try {
      const projects = await window.legkoraAPI.listProjects();
      for (const p of projects) {
        if (p.name === AppState.currentProject) continue;
        let json;
        try { json = await window.legkoraAPI.loadProject(p.name); } catch (e) { continue; }
        for (const it of (json.items || [])) {
          if (it.id && it.texture) out.push({ name: it.id, kind: "project", project: p.name, texture: it.texture, label: it.name });
        }
        for (const bl of (json.blocks || [])) {
          if (bl.id && bl.texture) out.push({ name: bl.id, kind: "project", project: p.name, texture: bl.texture, label: bl.name });
        }
      }
    } catch (e) { /* ignorieren */ }
    return out;
  },

  async openTemplatePicker(kind, onPick) {
    let entries;
    if (kind === "all") {
      const [items, blocks, projectEntries] = await Promise.all([
        window.legkoraAPI.listVanillaTextures("item"),
        window.legkoraAPI.listVanillaTextures("block"),
        this.collectOtherProjectEntries(),
      ]);
      entries = [
        ...projectEntries.map(e => ({ ...e, group: I18n.t("template.other_mods") })),
        ...items.map(n => ({ name: n, kind: "item", group: "Minecraft" })),
        ...blocks.map(n => ({ name: n, kind: "block", group: "Minecraft" })),
      ];
    } else {
      const names = await window.legkoraAPI.listVanillaTextures(kind);
      entries = names.map(n => ({ name: n, kind }));
    }
    const lastUsed = localStorage.getItem("legkora_last_template");
    let overlay = document.getElementById("template-picker");
    if (overlay) overlay.remove();
    overlay = document.createElement("div");
    overlay.id = "template-picker";
    overlay.className = "modal-overlay";
    overlay.innerHTML = `
      <div class="modal" style="max-width:680px">
        <h3>${I18n.t("template.title")} (${kind === "block" ? I18n.t("tab.blocks") : I18n.t("tab.items")})</h3>
        <p class="form-hint">${I18n.t("template.hint")}</p>
        <input id="tpl-search" placeholder="${I18n.t("template.search")}" style="width:100%;margin-bottom:10px">
        <div id="tpl-grid" class="tpl-grid"></div>
        <div class="modal-buttons">
          <button id="tpl-cancel">${I18n.t("common.cancel")}</button>
        </div>
      </div>`;
    document.body.appendChild(overlay);
    const grid = overlay.querySelector("#tpl-grid");
    const search = overlay.querySelector("#tpl-search");

    const render = async () => {
      const q = search.value.toLowerCase();
      grid.innerHTML = "";
      const shown = entries.filter(e =>
        e.name.toLowerCase().includes(q)
        || (e.group || "").toLowerCase().includes(q)
        || (e.project || "").toLowerCase().includes(q)
      ).slice(0, 300);
      for (const entry of shown) {
        const cell = document.createElement("div");
        cell.className = "tpl-cell";
        cell.title = (entry.project ? entry.project + ": " : "") + entry.name;
        const img = document.createElement("img");
        img.width = 32; img.height = 32;
        img.style.imageRendering = "pixelated";
        if (entry.kind === "project") {
          const raw = await window.legkoraAPI.loadTexture(entry.project, entry.texture);
          img.src = await this.cropFirstFrame(raw || "");
        } else {
          img.src = await this.cropFirstFrame(
            await window.legkoraAPI.readVanillaTexture(entry.kind, entry.name));
        }
        const label = document.createElement("span");
        label.textContent = entry.name;
        cell.append(img, label);
        if (lastUsed === (entry.project || "") + ":" + entry.name) {
          cell.classList.add("tpl-selected");
        }
        cell.onclick = () => {
          overlay.remove();
          localStorage.setItem("legkora_last_template",
            (entry.project || "") + ":" + entry.name);
          onPick(img.src, entry);
        };
        grid.appendChild(cell);
      }
    };
    search.oninput = render;
    overlay.querySelector("#tpl-cancel").onclick = () => overlay.remove();
    overlay.addEventListener("click", (e) => { if (e.target === overlay) overlay.remove(); });
    render();
  },

  // ---------- Zutaten-Auswahl: Items + Blöcke des Projekts
  _texCache: {},
  async _textureFor(id) {
    if (!id) return null;
    // Vanilla-Item/-Block: minecraft:<name>
    if (id.startsWith("minecraft:")) {
      const vanilla = id.slice("minecraft:".length);
      if (this._texCache[id]) return this._texCache[id];
      const url = await window.legkoraAPI.readVanillaTexture("item", vanilla)
        || await window.legkoraAPI.readVanillaTexture("block", vanilla);
      if (url) this._texCache[id] = url;
      return url;
    }
    const all = [...(AppState.data.items || []), ...(AppState.data.blocks || [])];
    let obj = all.find(o => o.id === id);
    // Nicht im aktuellen Projekt? Dann in anderen importierten Projekten suchen
    if (!obj) {
      const foreign = await this.findInOtherProjects(id);
      if (foreign) {
        if (this._texCache["fp:" + id]) return this._texCache["fp:" + id];
        const url = await window.legkoraAPI.loadTexture(foreign.project, foreign.texture);
        if (url) this._texCache["fp:" + id] = url;
        return url || null;
      }
      return null;
    }
    if (this._texCache[id]) return this._texCache[id];
    const dataUrl = obj.texture.startsWith("data:")
      ? obj.texture
      : await window.legkoraAPI.loadTexture(AppState.currentProject, obj.texture);
    if (dataUrl) this._texCache[id] = dataUrl;
    return dataUrl;
  },

  _otherItems: null,
  async findInOtherProjects(id) {
    if (!this._otherItems) {
      const entries = await this.collectOtherProjectEntries();
      this._otherItems = {};
      for (const e of entries) {
        if (!this._otherItems[e.name]) this._otherItems[e.name] = e;
      }
    }
    return this._otherItems[id] || null;
  },

  _iconCache: {},
  _bindIconCanvas(canvas, getValue) {
    const ctx = canvas.getContext("2d");
    ctx.imageSmoothingEnabled = false;
    const update = async () => {
      ctx.clearRect(0, 0, canvas.width, canvas.height);
      const dataUrl = await this._textureFor(getValue());
      if (!dataUrl) return;
      const img = new Image();
      img.onload = () => ctx.drawImage(img, 0, 0, canvas.width, canvas.height);
      img.src = dataUrl;
    };
    return update;
  },

  // ---------- Vanilla-Item-Namen (de_de / en_us aus dem Resource-Pack)
  _langCache: {},
  async vanillaDisplayName(id) {
    const lang = I18n.current === "de" ? "de" : "en";
    if (!this._langCache[lang]) {
      this._langCache[lang] = await window.legkoraAPI.readVanillaLang(lang) || {};
    }
    const table = this._langCache[lang];
    return table["item.minecraft." + id] || table["block.minecraft." + id] || null;
  },

  // ---------- Item-Suche für Rezept-Slots (kein Dropdown!)
  // Zeigt echte Items: eigene Mod + Vanilla + andere importierte Mods,
  // mit lokalisierten Namen (Deutsch/Englisch je nach Programmsprache)
  // und immer nur einer Textur (erster Frame bei animierten).
  async collectSearchEntries() {
    const out = [];
    // Textur-Zustands-Varianten sind keine echten Registry-Items und dürfen
    // in Crafting-Rezepten nicht erscheinen (sonst schlägt das Crafting fehl).
    const INVALID_RECIPE_ITEM_PATTERNS = [
      /_bundle_open(_back|_front)?$/,
      /^bow_pulling_\d+$/,
      /^crossbow_(arrow|firework|standby|pulling_\d+)$/,
      /_in_hand$/,
      /^(abandoned_camp|buried_\w+|desert_\w+)_map$/,
    ];
    const isCraftableItem = (id) =>
      !INVALID_RECIPE_ITEM_PATTERNS.some((re) => re.test(id));
    const current = AppState.data;
    for (const it of (current.items || [])) {
      out.push({ value: it.id, name: it.name || it.id, sub: it.id, project: AppState.currentProject, texture: it.texture, kind: "project" });
    }
    for (const bl of (current.blocks || [])) {
      out.push({ value: bl.id, name: bl.name || bl.id, sub: bl.id, project: AppState.currentProject, texture: bl.texture, kind: "project" });
    }
    const [vItems, vBlocks] = await Promise.all([
      window.legkoraAPI.listVanillaTextures("item"),
      window.legkoraAPI.listVanillaTextures("block"),
    ]);
    for (const n of vItems) if (isCraftableItem(n)) out.push({ value: "minecraft:" + n, name: await this.vanillaDisplayName(n) || n, sub: n, kind: "vanilla", vKind: "item" });
    for (const n of vBlocks) if (isCraftableItem(n)) out.push({ value: "minecraft:" + n, name: await this.vanillaDisplayName(n) || n, sub: n, kind: "vanilla", vKind: "block" });
    for (const e of await this.collectOtherProjectEntries()) {
      out.push({ value: e.name, name: e.label || e.name, sub: e.project + ": " + e.name, project: e.project, texture: e.texture, kind: "project" });
    }
    return out;
  },

  async entryThumbnail(entry) {
    if (entry.kind === "vanilla") {
      return this.cropFirstFrame(
        await window.legkoraAPI.readVanillaTexture(entry.vKind, entry.sub));
    }
    const project = entry.project || AppState.currentProject;
    const raw = await window.legkoraAPI.loadTexture(project, entry.texture);
    return this.cropFirstFrame(raw || "");
  },

  // ---------- Inline-SVG-Icons (schwarz-weiß, currentColor) ----------
  _svg(paths, vb = "0 0 24 24") {
    return `<svg width="16" height="16" viewBox="${vb}" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" style="vertical-align:middle">${paths}</svg>`;
  },
  iconZoomIn() {
    return this._svg('<circle cx="10.5" cy="10.5" r="6.5"/><line x1="20" y1="20" x2="15.5" y2="15.5"/><line x1="10.5" y1="7.5" x2="10.5" y2="13.5"/><line x1="7.5" y1="10.5" x2="13.5" y2="10.5"/>');
  },
  iconZoomOut() {
    return this._svg('<circle cx="10.5" cy="10.5" r="6.5"/><line x1="20" y1="20" x2="15.5" y2="15.5"/><line x1="7.5" y1="10.5" x2="13.5" y2="10.5"/>');
  },
  iconTrash() {
    return this._svg('<path d="M4 7h16"/><path d="M9 7V4h6v3"/><path d="M6 7l1 13h10l1-13"/><line x1="10" y1="11" x2="10" y2="17"/><line x1="14" y1="11" x2="14" y2="17"/>');
  },
  // Platzhalter für Einträge ohne Textur, als SVG-Data-URI
  emptyTexturePlaceholder() {
    const svg = '<svg xmlns="http://www.w3.org/2000/svg" width="16" height="16" viewBox="0 0 16 16">' +
      '<rect width="16" height="16" fill="#d0d0d0"/>' +
      '<rect x="0.5" y="0.5" width="15" height="15" fill="none" stroke="#909090"/>' +
      '<path d="M5 5a3 3 0 1 1 4.5 2.6C8.6 8.2 8 8.7 8 9.8" fill="none" stroke="#707070" stroke-width="1.4" stroke-linecap="round"/>' +
      '<circle cx="8" cy="12.4" r="1" fill="#707070"/></svg>';
    return "data:image/svg+xml;utf8," + encodeURIComponent(svg);
  },

  async openItemSearch(onPick) {
    const entries = await this.collectSearchEntries();
    // Quelle markieren: eigene Mod / andere Legkora-Mods / Vanilla
    for (const e of entries) {
      e.source = e.kind === "vanilla" ? "vanilla"
        : (e.project === AppState.currentProject ? "own" : "other");
    }
    let filter = "all";
    let thumbSize = 32; // Zoom: 16-96 px
    let overlay = document.getElementById("item-search");
    if (overlay) overlay.remove();
    overlay = document.createElement("div");
    overlay.id = "item-search";
    overlay.className = "modal-overlay";
    overlay.innerHTML = `
      <div class="modal" style="max-width:560px">
        <h3>${I18n.t("search.title")}</h3>
        <div class="is-filters">
          <button type="button" data-filter="all" class="selected">${I18n.t("filter.all")}</button>
          <button type="button" data-filter="own">${I18n.t("filter.own")}</button>
          <button type="button" data-filter="vanilla">${I18n.t("filter.vanilla")}</button>
          <button type="button" data-filter="other">${I18n.t("filter.other")}</button>
        </div>
        <div class="is-toolbar">
          <input id="is-search" placeholder="${I18n.t("template.search")}" style="flex:1">
          <button type="button" id="is-zoom-out" title="${I18n.t("search.zoom_out")}" style="width:30px;height:30px;padding:4px">${this.iconZoomOut()}</button>
          <button type="button" id="is-zoom-in" title="${I18n.t("search.zoom_in")}" style="width:30px;height:30px;padding:4px">${this.iconZoomIn()}</button>
        </div>
        <div id="is-grid" class="is-list"></div>
        <div class="modal-buttons">
          <button id="is-clear" class="danger">${this.iconTrash()} ${I18n.t("pixel.clear")}</button>
          <button id="is-cancel">${I18n.t("common.cancel")}</button>
        </div>
      </div>`;
    document.body.appendChild(overlay);
    const grid = overlay.querySelector("#is-grid");
    const search = overlay.querySelector("#is-search");

    overlay.querySelectorAll(".is-filters button").forEach(btn => {
      btn.onclick = () => {
        filter = btn.dataset.filter;
        overlay.querySelectorAll(".is-filters button").forEach(b =>
          b.classList.toggle("selected", b === btn));
        render();
      };
    });

    const render = async () => {
      const q = search.value.toLowerCase();
      grid.innerHTML = "";
      const shown = entries.filter(e =>
        (filter === "all" || e.source === filter)
        && (e.name.toLowerCase().includes(q) || e.sub.toLowerCase().includes(q))
      ).slice(0, 200);
      for (const entry of shown) {
        const row = document.createElement("div");
        row.className = "is-row";
        const img = document.createElement("img");
        img.width = thumbSize; img.height = thumbSize;
        img.style.imageRendering = "pixelated";
        img.onerror = () => { img.onerror = null; img.src = this.emptyTexturePlaceholder(); };
        const thumb = await this.entryThumbnail(entry);
        img.src = thumb || this.emptyTexturePlaceholder();
        const tag = entry.source === "vanilla" ? "" :
          ` <span class="is-tag">${this.esc(entry.source === "other" ? (entry.project || "") : I18n.t("filter.own"))}</span>`;
        const txt = document.createElement("div");
        txt.innerHTML = `<b>${this.esc(entry.name)}</b>${tag}<br><span class="is-sub">${this.esc(entry.sub)}</span>`;
        row.append(img, txt);
        row.onclick = () => { overlay.remove(); onPick(entry); };
        grid.appendChild(row);
      }
      if (!shown.length) {
        grid.innerHTML = `<p class="form-hint">${I18n.t("search.none")}</p>`;
      }
    };
    search.oninput = render;
    search.focus();
    overlay.querySelector("#is-zoom-in").onclick = () => {
      thumbSize = Math.min(96, thumbSize + 16);
      render();
    };
    overlay.querySelector("#is-zoom-out").onclick = () => {
      thumbSize = Math.max(16, thumbSize - 16);
      render();
    };
    overlay.querySelector("#is-cancel").onclick = () => overlay.remove();
    overlay.querySelector("#is-clear").onclick = () => { overlay.remove(); onPick(null); };
    overlay.addEventListener("click", (e) => { if (e.target === overlay) overlay.remove(); });
    render();
  },

  // Rezept-Slot: klickbares Minecraft-Feld OHNE Dropdown
  makeIngredientSlot(slotId, value) {
    return `<div class="mc-slot" id="${slotId}" data-value="${this.esc(value || "")}" title="${I18n.t("search.click")}">
      <canvas class="ing-icon" width="32" height="32"></canvas>
    </div>`;
  },

  async bindRecipeSlots(container) {
    const slotUrl = await this.slotSprite();
    for (const slot of container.querySelectorAll(".mc-slot[id]")) {
      if (slotUrl) slot.style.backgroundImage = `url(${slotUrl})`;
      const canvas = slot.querySelector(".ing-icon");
      if (!canvas) continue;
      const update = this._bindIconCanvas(canvas, () => slot.dataset.value);
      update();
      slot.onclick = () => {
        this.openItemSearch((entry) => {
          if (entry === null) slot.dataset.value = "";
          else slot.dataset.value = entry.value;
          // Icon neu zeichnen
          const ctx = canvas.getContext("2d");
          ctx.clearRect(0, 0, 32, 32);
          this._textureFor(slot.dataset.value).then((dataUrl) => {
            if (!dataUrl) return;
            const img = new Image();
            img.onload = () => ctx.drawImage(img, 0, 0, 32, 32);
            img.src = dataUrl;
          });
        });
      };
    }
  },

  ingredientOptions() {
    const items = AppState.data.items || [];
    const blocks = AppState.data.blocks || [];
    const opt = (o) => `<option value="${this.esc(o.id)}">${this.esc(o.id)} (${this.esc(o.name || "")})</option>`;
    let html = '<option value="">— leer —</option>';
    if (items.length) html += '<optgroup label="' + I18n.t("tab.items") + '">' + items.map(opt).join("") + "</optgroup>";
    if (blocks.length) html += '<optgroup label="' + I18n.t("tab.blocks") + '">' + blocks.map(opt).join("") + "</optgroup>";
    return html;
  },

  // Vanilla-Items/-Blöcke des Resource-Packs (Namen gecacht)
  // Vanilla-Items/-Blöcke nur über die Suche (Lupen-Button), nicht im Dropdown

  // Select + Icon des gewählten Items/Blocks, im Minecraft-Slot-Rahmen
  async slotSprite() {
    if (this._slotSprite) return this._slotSprite;
    const url = await window.legkoraAPI.readVanillaGui("slot");
    if (url) this._slotSprite = url;
    return url;
  },

  // ============================================================ Items
  renderItemList() {
    const list = this.el("item-list");
    list.innerHTML = "";
    (AppState.data.items || []).forEach((item, i) => {
      const li = document.createElement("li");
      li.innerHTML = `<span class="item-id">${this.esc(item.id)}</span>
        <span>${this.esc(item.name)}</span>`;
      const actions = document.createElement("span");
      actions.className = "list-actions";
      const editBtn = document.createElement("button");
      editBtn.textContent = I18n.t("common.edit");
      editBtn.onclick = () => this.renderItem(item, i);
      const delBtn = document.createElement("button");
      delBtn.className = "danger";
      delBtn.textContent = I18n.t("common.delete");
      delBtn.onclick = async () => {
        if (await App.modal(I18n.t("dialog.delete_confirm"))) {
          if (item.texture && !item.texture.startsWith("data:")) {
            await window.legkoraAPI.deleteTexture(AppState.currentProject, item.texture);
          }
          AppState.data.items.splice(i, 1);
          App.markDirty();
          this.renderItemList();
          App.toast(I18n.t("toast.deleted"));
        }
      };
      actions.append(editBtn, delBtn);
      li.appendChild(actions);
      list.appendChild(li);
    });
    this.el("item-form").innerHTML = "";
    this.el("item-new").onclick = () => this.renderItem(null, undefined);
  },

  // Dropdown-Optionen: alle Skripte (Trigger-Blöcke) des Projekts
  scriptOptions(selected) {
    let ids = [];
    if (AppState.workspace) {
      ids = AppState.workspace.getTopBlocks(false)
        .filter(b => b.type === "legkora_trigger" || b.type === "legkora_sound_trigger")
        .map(b => b.getFieldValue("SCRIPT_ID")).filter(Boolean);
    }
    if (!ids.length) ids = (AppState.data.scripts || []).map(s => s.id).filter(Boolean);
    return [...new Set(ids)].map(id =>
      `<option value="${this.esc(id)}" ${selected === id ? "selected" : ""}>${this.esc(id)}</option>`).join("");
  },

  renderItem(item, index) {    const f = this.el("item-form");
    const currentTexture = item?.texture || AppState.pendingTexture || "";
    const isExternal = currentTexture && !currentTexture.startsWith("data:");
    f.innerHTML = `
      <div class="form-card">
        <h3>${item ? I18n.t("common.edit") : I18n.t("item.new")}</h3>
        <label>${I18n.t("item.id")} *</label>
        <input id="i-id" value="${this.esc(item?.id || "")}" ${item ? "disabled" : ""}>
        <label>${I18n.t("item.name")} *</label>
        <input id="i-name" value="${this.esc(item?.name || "")}">
        <label>${I18n.t("item.max_stack")}</label>
        <input id="i-stack" type="number" min="1" max="99" value="${item?.maxStack ?? 64}">
        <label>${I18n.t("item.rarity")}</label>
        <select id="i-rarity">
          ${["common", "uncommon", "rare", "epic"].map(r =>
            `<option value="${r}" ${item?.rarity === r ? "selected" : ""}>${r}</option>`).join("")}
        </select>
        <label>${I18n.t("item.durability")}</label>
        <input id="i-dur" type="number" min="0" value="${item?.durability ?? ""}">
        <label>${I18n.t("item.tooltip")}</label>
        <textarea id="i-tooltip" rows="3">${this.esc((item?.tooltip || []).join("\n"))}</textarea>
        <label>${I18n.t("item.on_use")}</label>
        <select id="i-onuse">
          <option value="">${I18n.t("item.on_use_none")}</option>
          ${this.scriptOptions(item?.onUse)}
        </select>
        <label style="display:flex;align-items:center;gap:6px;margin-top:6px">
          <input type="checkbox" id="i-disc" ${item?.disc ? "checked" : ""}>
          ${I18n.t("item.disc")}
        </label>
        <div id="i-disc-config" ${item?.disc ? "" : "hidden"}>
          <label>${I18n.t("item.disc_sound")}</label>
          <select id="i-disc-sound">
            ${(AppState.data.sounds || []).map(s =>
              `<option value="${this.esc(s.id)}" ${item?.sound === s.id ? "selected" : ""}>${this.esc(s.id)}</option>`).join("")
              || `<option value="">${I18n.t("item.disc_none")}</option>`}
          </select>
        </div>
        <label>${I18n.t("pixel.texture")}</label>
        <div class="texture-field">
          <canvas id="i-tex-preview" width="64" height="64"></canvas>
          <button id="i-tex-edit" type="button">${I18n.t("pixel.edit")}</button>
          <button id="i-tex-template" type="button">${I18n.t("template.button")}</button>
          <button id="i-tex-browse" type="button">${I18n.t("common.browse")}</button>
          <button id="i-tex-clear" type="button">${I18n.t("pixel.clear")}</button>
        </div>
        <div class="form-actions">
          <button id="i-save" class="primary">${I18n.t("common.save")}</button>
        </div>
      </div>`;

    const previewCanvas = this.el("i-tex-preview");
    const previewCtx = previewCanvas.getContext("2d");
    previewCtx.imageSmoothingEnabled = false;

    async function drawPreview(dataUrl) {
      if (!dataUrl) return;
      const img = new Image();
      img.onload = () => {
        previewCtx.clearRect(0, 0, 64, 64);
        previewCtx.drawImage(img, 0, 0, 64, 64);
      };
      img.src = dataUrl;
    }

    (async () => {
      if (!currentTexture) return;
      const dataUrl = isExternal
        ? await window.legkoraAPI.loadTexture(AppState.currentProject, currentTexture)
        : currentTexture;
      drawPreview(dataUrl);
    })();

    const saveItemTexture = async (dataUrl) => {
      const itemId = this.el("i-id").value.trim() || "temp";
      const result = await window.legkoraAPI.saveTexture(
        AppState.currentProject, "item", itemId, dataUrl);
      if (result.ok) {
        if (item) item.texture = result.path;
        else AppState.pendingTexture = result.path;
        drawPreview(dataUrl);
        App.markDirty();
        App.toast(I18n.t("toast.texture_updated"));
      }
    };

    this.addHelp(f.querySelector(".form-card"), "help.items");

    this.el("i-disc").onchange = () => {
      this.el("i-disc-config").hidden = !this.el("i-disc").checked;
    };

    this.el("i-tex-edit").onclick = async () => {
      let existing = null;
      if (currentTexture) {
        existing = isExternal
          ? await window.legkoraAPI.loadTexture(AppState.currentProject, currentTexture)
          : currentTexture;
      }
      PixelEditor.open(existing, saveItemTexture);
    };

    this.el("i-tex-template").onclick = () => {
      this.openTemplatePicker("item", (dataUrl) => PixelEditor.open(dataUrl, saveItemTexture));
    };

    this.el("i-tex-browse").onclick = async () => {
      const result = await window.legkoraAPI.pickTexture(AppState.currentProject, "item");
      if (!result?.ok) return;
      if (item) item.texture = result.path; else AppState.pendingTexture = result.path;
      drawPreview(await window.legkoraAPI.loadTexture(AppState.currentProject, result.path));
      App.markDirty();
      App.toast(I18n.t("toast.texture_updated"));
    };

    this.el("i-tex-clear").onclick = async () => {
      const tex = item?.texture || AppState.pendingTexture;
      if (tex && !tex.startsWith("data:")) {
        await window.legkoraAPI.deleteTexture(AppState.currentProject, tex);
      }
      previewCtx.clearRect(0, 0, 64, 64);
      if (item) item.texture = "";
      AppState.pendingTexture = null;
      App.markDirty();
      App.toast(I18n.t("toast.texture_removed"));
    };

    this.el("i-save").onclick = () => {
      const obj = {
        id: this.el("i-id").value.trim(),
        name: this.el("i-name").value.trim(),
        maxStack: parseInt(this.el("i-stack").value) || 64,
        rarity: this.el("i-rarity").value,
        tooltip: this.el("i-tooltip").value.split("\n").filter(Boolean),
      };
      const dur = this.el("i-dur").value;
      if (dur) obj.durability = parseInt(dur);
      const onUse = this.el("i-onuse")?.value;
      if (onUse) obj.onUse = onUse;
      if (this.el("i-disc").checked) {
        const soundId = this.el("i-disc-sound").value;
        if (soundId) {
          obj.disc = true;
          obj.sound = soundId;
          const snd = (AppState.data.sounds || []).find(s => s.id === soundId);
          if (snd?.duration) obj.discLength = snd.duration;
        }
      }
      const tex = item?.texture || AppState.pendingTexture;
      if (tex) obj.texture = tex;
      AppState.pendingTexture = null;

      if (!obj.id) { App.toast(I18n.t("item.id") + "?"); return; }
      if (index !== undefined) AppState.data.items[index] = obj;
      else AppState.data.items.push(obj);

      App.markDirty();
      this.renderItemList();
      App.toast(I18n.t("toast.saved"));
    };
  },

  // ============================================================ Blöcke
  renderBlockList() {
    const list = this.el("block-list");
    list.innerHTML = "";
    (AppState.data.blocks || []).forEach((block, i) => {
      const li = document.createElement("li");
      li.innerHTML = `<span class="item-id">${this.esc(block.id)}</span>
        <span>${this.esc(block.name)}</span>`;
      const actions = document.createElement("span");
      actions.className = "list-actions";
      const editBtn = document.createElement("button");
      editBtn.textContent = I18n.t("common.edit");
      editBtn.onclick = () => this.renderBlock(block, i);
      const delBtn = document.createElement("button");
      delBtn.className = "danger";
      delBtn.textContent = I18n.t("common.delete");
      delBtn.onclick = async () => {
        if (await App.modal(I18n.t("dialog.delete_confirm"))) {
          AppState.data.blocks.splice(i, 1);
          App.markDirty();
          this.renderBlockList();
          App.toast(I18n.t("toast.deleted"));
        }
      };
      actions.append(editBtn, delBtn);
      li.appendChild(actions);
      list.appendChild(li);
    });
    this.el("block-form").innerHTML = "";
    this.el("block-new").onclick = () => this.renderBlock(null, undefined);
  },

  renderBlock(block, index) {
    const f = this.el("block-form");
    const currentTexture = block?.texture || "";
    const isExternal = currentTexture && !currentTexture.startsWith("data:");
    f.innerHTML = `
      <div class="form-card">
        <h3>${block ? I18n.t("common.edit") : I18n.t("block.new")}</h3>
        <label>${I18n.t("block.id")} *</label>
        <input id="b-id" value="${this.esc(block?.id || "")}" ${block ? "disabled" : ""}>
        <label>${I18n.t("block.name")} *</label>
        <input id="b-name" value="${this.esc(block?.name || "")}">
        <label>${I18n.t("block.hardness")}</label>
        <input id="b-hard" type="number" step="0.1" min="0" value="${block?.hardness ?? 1}">
        <label>${I18n.t("block.light_level")}</label>
        <input id="b-light" type="number" min="0" max="15" value="${block?.lightLevel ?? 0}">
        <label>${I18n.t("block.drops")}</label>
        <input id="b-drops" value="${this.esc(block?.drops || "")}">
        <label>${I18n.t("pixel.texture")}</label>
        <div class="texture-field" id="b-single-tex-field">
          <canvas id="b-tex-preview" width="64" height="64"></canvas>
          <button id="b-tex-edit" type="button">${I18n.t("pixel.edit")}</button>
          <button id="b-tex-template" type="button">${I18n.t("template.button")}</button>
          <button id="b-tex-browse" type="button">${I18n.t("common.browse")}</button>
          <button id="b-tex-clear" type="button">${I18n.t("pixel.clear")}</button>
        </div>
        <label style="display:flex;align-items:center;gap:6px;margin-top:6px">
          <input type="checkbox" id="b-single-tex" ${block?.textures ? "" : "checked"}>
          ${I18n.t("block.single_texture")}
        </label>
        <div id="b-faces" hidden></div>
        <div class="form-actions">
          <button id="b-save" class="primary">${I18n.t("common.save")}</button>
        </div>
      </div>`;

    const previewCanvas = this.el("b-tex-preview");
    const previewCtx = previewCanvas.getContext("2d");
    previewCtx.imageSmoothingEnabled = false;

    async function drawPreview(dataUrl) {
      if (!dataUrl) return;
      const img = new Image();
      img.onload = () => {
        previewCtx.clearRect(0, 0, 64, 64);
        previewCtx.drawImage(img, 0, 0, 64, 64);
      };
      img.src = dataUrl;
    }
    (async () => {
      if (!currentTexture) return;
      drawPreview(isExternal
        ? await window.legkoraAPI.loadTexture(AppState.currentProject, currentTexture)
        : currentTexture);
    })();

    const saveBlockTexture = async (dataUrl) => {
      const blockId = this.el("b-id").value.trim() || "temp";
      const result = await window.legkoraAPI.saveTexture(
        AppState.currentProject, "block", blockId, dataUrl);
      if (result.ok) {
        if (block) block.texture = result.path;
        drawPreview(dataUrl);
        App.markDirty();
        App.toast(I18n.t("toast.texture_updated"));
      }
    };

    this.addHelp(f.querySelector(".form-card"), "help.blocks");

    // ---------- Seiten-Texturen (4 Seiten + oben/unten) ----------
    const FACES = ["north", "south", "east", "west", "top", "bottom"];
    const faceTex = Object.assign({}, block?.textures || {});
    const facesEl = this.el("b-faces");
    const singleField = this.el("b-single-tex-field");

    const drawFacePreview = (face, dataUrl) => {
      const canvas = this.el("b-face-" + face);
      if (!canvas || !dataUrl) return;
      const ctx = canvas.getContext("2d");
      ctx.imageSmoothingEnabled = false;
      const img = new Image();
      img.onload = () => {
        ctx.clearRect(0, 0, 32, 32);
        ctx.drawImage(img, 0, 0, 32, 32);
      };
      img.src = dataUrl;
    };

    const loadFaceTexture = async (spec) => {
      if (!spec) return null;
      return spec.startsWith("data:")
        ? spec
        : await window.legkoraAPI.loadTexture(AppState.currentProject, spec);
    };

    const renderFaces = async () => {
      facesEl.innerHTML = FACES.map((face) => `
        <div class="texture-field" style="margin-top:6px">
          <canvas id="b-face-${face}" width="32" height="32"></canvas>
          <span style="min-width:110px">${I18n.t("block.face_" + face)}</span>
          <button id="b-face-edit-${face}" type="button">${I18n.t("pixel.edit")}</button>
          <button id="b-face-browse-${face}" type="button">${I18n.t("common.browse")}</button>
          <button id="b-face-clear-${face}" type="button">${I18n.t("pixel.clear")}</button>
        </div>`).join("");
      for (const face of FACES) {
        const spec = faceTex[face];
        if (spec) drawFacePreview(face, await loadFaceTexture(spec));
        this.el("b-face-edit-" + face).onclick = async () => {
          const existing = await loadFaceTexture(faceTex[face]);
          PixelEditor.open(existing, async (dataUrl) => {
            const blockId = this.el("b-id").value.trim() || "temp";
            const result = await window.legkoraAPI.saveTexture(
              AppState.currentProject, "block", blockId + "_" + face, dataUrl);
            if (result.ok) {
              faceTex[face] = result.path;
              drawFacePreview(face, dataUrl);
              App.markDirty();
              App.toast(I18n.t("toast.texture_updated"));
            }
          });
        };
        this.el("b-face-browse-" + face).onclick = async () => {
          const result = await window.legkoraAPI.pickTexture(AppState.currentProject, "block");
          if (!result?.ok) return;
          faceTex[face] = result.path;
          drawFacePreview(face, await window.legkoraAPI.loadTexture(AppState.currentProject, result.path));
          App.markDirty();
          App.toast(I18n.t("toast.texture_updated"));
        };
        this.el("b-face-clear-" + face).onclick = () => {
          if (faceTex[face] && !faceTex[face].startsWith("data:")) {
            window.legkoraAPI.deleteTexture(AppState.currentProject, faceTex[face]);
          }
          faceTex[face] = "";
          const canvas = this.el("b-face-" + face);
          if (canvas) canvas.getContext("2d").clearRect(0, 0, 32, 32);
          App.markDirty();
          App.toast(I18n.t("toast.texture_removed"));
        };
      }
    };

    const applyTextureMode = () => {
      const single = this.el("b-single-tex").checked;
      singleField.hidden = !single;
      if (!single) {
        // Beim ersten Umschalten die einzelne Textur auf alle Seiten übernehmen
        if (currentTexture && FACES.every((face) => !faceTex[face])) {
          FACES.forEach((face) => { faceTex[face] = currentTexture; });
        }
        renderFaces();
      }
      facesEl.hidden = single;
    };
    this.el("b-single-tex").onchange = applyTextureMode;
    if (!this.el("b-single-tex").checked) applyTextureMode();

    this.el("b-tex-edit").onclick = async () => {
      let existing = null;
      if (currentTexture) {
        existing = isExternal
          ? await window.legkoraAPI.loadTexture(AppState.currentProject, currentTexture)
          : currentTexture;
      }
      PixelEditor.open(existing, saveBlockTexture);
    };

    this.el("b-tex-template").onclick = () => {
      this.openTemplatePicker("block", (dataUrl) => PixelEditor.open(dataUrl, saveBlockTexture));
    };

    this.el("b-tex-browse").onclick = async () => {
      const result = await window.legkoraAPI.pickTexture(AppState.currentProject, "block");
      if (!result?.ok) return;
      if (block) block.texture = result.path;
      drawPreview(await window.legkoraAPI.loadTexture(AppState.currentProject, result.path));
      App.markDirty();
      App.toast(I18n.t("toast.texture_updated"));
    };

    this.el("b-tex-clear").onclick = async () => {
      if (isExternal && block?.texture) {
        await window.legkoraAPI.deleteTexture(AppState.currentProject, block.texture);
      }
      previewCtx.clearRect(0, 0, 64, 64);
      if (block) block.texture = "";
      App.markDirty();
      App.toast(I18n.t("toast.texture_removed"));
    };

    this.el("b-save").onclick = () => {
      const obj = {
        id: this.el("b-id").value.trim(),
        name: this.el("b-name").value.trim(),
        hardness: parseFloat(this.el("b-hard").value) || 0,
        lightLevel: parseInt(this.el("b-light").value) || 0,
        drops: this.el("b-drops").value.trim() || undefined,
      };
      if (this.el("b-single-tex").checked) {
        if (block?.texture) obj.texture = block.texture;
      } else {
        const textures = {};
        let any = false;
        FACES.forEach((face) => {
          if (faceTex[face]) { textures[face] = faceTex[face]; any = true; }
        });
        if (any) obj.textures = textures;
      }
      if (!obj.id) { App.toast(I18n.t("block.id") + "?"); return; }
      if (index !== undefined) AppState.data.blocks[index] = obj;
      else AppState.data.blocks.push(obj);
      App.markDirty();
      this.renderBlockList();
      App.toast(I18n.t("toast.saved"));
    };
  },

  // ============================================================ Rezepte
  renderRecipeList() {
    const list = this.el("recipe-list");
    list.innerHTML = "";
    (AppState.data.recipes || []).forEach((recipe, i) => {
      const li = document.createElement("li");
      const resObj = getRecipeResult(recipe);
      li.innerHTML = `<span class="item-id">${this.esc(recipe.type || "shaped")}</span>
        <span>→ ${this.esc(resObj.item || "?")} ×${resObj.count || 1}</span>`;
      const actions = document.createElement("span");
      actions.className = "list-actions";
      const editBtn = document.createElement("button");
      editBtn.textContent = I18n.t("common.edit");
      editBtn.onclick = () => this.renderRecipe(recipe, i);
      const delBtn = document.createElement("button");
      delBtn.className = "danger";
      delBtn.textContent = I18n.t("common.delete");
      delBtn.onclick = async () => {
        if (await App.modal(I18n.t("dialog.delete_confirm"))) {
          AppState.data.recipes.splice(i, 1);
          App.markDirty();
          this.renderRecipeList();
          App.toast(I18n.t("toast.deleted"));
        }
      };
      actions.append(editBtn, delBtn);
      li.appendChild(actions);
      list.appendChild(li);
    });
    this.el("recipe-form").innerHTML = "";
    this.el("recipe-new").onclick = () => this.renderRecipe(null, undefined);
  },

  async renderRecipe(recipe, index) {
    const f = this.el("recipe-form");
    const pat = recipe?.pattern || ["   ", "   ", "   "];
    const cell = (r, c) => {
      const letter = (pat[r] || "   ")[c] || " ";
      const id = letter === " " ? "" : (recipe?.key?.[letter] || "");
      return `<div class="recipe-slot">${this.makeIngredientSlot(`r-cell-${r}-${c}`, id)}</div>`;
    };
    f.innerHTML = `
      <div class="form-card">
        <h3>${recipe ? I18n.t("common.edit") : I18n.t("recipe.new")}</h3>
        <p class="form-hint">${I18n.t("recipe.hint")}</p>
        <label>${I18n.t("recipe.type")}</label>
        <select id="r-type">
          <option value="shaped" ${recipe?.type !== "shapeless" ? "selected" : ""}>${I18n.t("recipe.type.shaped")}</option>
          <option value="shapeless" ${recipe?.type === "shapeless" ? "selected" : ""}>${I18n.t("recipe.type.shapeless")}</option>
        </select>

        <div id="r-shaped-area">
          <label>${I18n.t("recipe.grid_label")}</label>
          <div class="recipe-table">
            ${[0, 1, 2].map(r => [0, 1, 2].map(c => cell(r, c)).join("")).join("")}
          </div>
          <div class="recipe-result">
            <span class="recipe-arrow">→</span>
            <span>${I18n.t("recipe.result")}:</span>
            ${this.makeIngredientSlot("r-result", Forms.getRecipeResult(recipe).item || "")}
            <label style="margin:0">${I18n.t("recipe.count")}</label>
            <input id="r-count" type="number" min="1" value="${recipe?.count ?? 1}" style="width:70px">
          </div>
        </div>

        <div id="r-shapeless-area" style="display:none">
          <label>${I18n.t("recipe.shapeless_label")}</label>
          <div id="r-shapeless-list">
            ${(recipe?.shapeless || []).map((id, i) => this.makeIngredientSlot(`r-sl-${i}`, id)).join("")}
          </div>
          <button id="r-sl-add" type="button">${I18n.t("recipe.add_ingredient")}</button>
        </div>

        <div class="form-actions">
          <button id="r-save" class="primary">${I18n.t("common.save")}</button>
        </div>
      </div>`;

    const card = f.querySelector(".form-card");
    this.addHelp(card, "help.recipes");

    const shapedArea = this.el("r-shaped-area");
    const shapelessArea = this.el("r-shapeless-area");
    const syncType = () => {
      const shaped = this.el("r-type").value === "shaped";
      shapedArea.style.display = shaped ? "" : "none";
      shapelessArea.style.display = shaped ? "none" : "";
    };
    this.el("r-type").onchange = syncType;
    syncType();

    this.bindRecipeSlots(card);

    this.el("r-sl-add").onclick = () => {
      const i = shapelessArea.querySelectorAll(".mc-slot").length;
      if (i >= 9) return;
      const div = document.createElement("div");
      div.innerHTML = this.makeIngredientSlot(`r-sl-${i}`, "");
      shapelessArea.querySelector("#r-shapeless-list").appendChild(div.firstElementChild);
      this.bindRecipeSlots(shapelessArea.querySelector("#r-shapeless-list"));
    };

    this.el("r-save").onclick = () => {
      const type = this.el("r-type").value;
      const result = this.el("r-result").dataset.value;
      const count = parseInt(this.el("r-count").value) || 1;
      if (!result) { App.toast(I18n.t("recipe.result") + "?"); return; }

      let pattern, key, shapeless;
      if (type === "shaped") {
        const letters = "ABCDEFGHI";
        const used = [];
        pattern = [0, 1, 2].map(r => [0, 1, 2].map(c => {
          const id = this.el(`r-cell-${r}-${c}`).dataset.value || " ";
          if (id === " ") return " ";
          let pos = used.findIndex(u => u === id);
          if (pos === -1) { used.push(id); pos = used.length - 1; }
          return letters[pos];
        }).join(""));
        key = {};
        used.forEach((id, i) => { key[letters[i]] = id; });
      } else {
        shapeless = [...shapelessArea.querySelectorAll(".mc-slot")]
          .map(s => s.dataset.value).filter(Boolean);
        if (!shapeless.length) { App.toast(I18n.t("recipe.result") + "?"); return; }
        const letters = "ABCDEFGHI";
        pattern = [shapeless.map((_, i) => letters[i]).join("").padEnd(3, " "), "   ", "   "];
        key = {};
        shapeless.forEach((id, i) => { key[letters[i]] = id; });
      }

      const obj = { type, result, count, pattern, key };
      if (shapeless) obj.shapeless = shapeless;
      if (index !== undefined) AppState.data.recipes[index] = obj;
      else AppState.data.recipes.push(obj);
      App.markDirty();
      this.renderRecipeList();
      App.toast(I18n.t("toast.saved"));
    };
  },


  renderSoundList() {
    if (!Array.isArray(AppState.data.sounds)) AppState.data.sounds = [];
    const list = this.el("sound-list");
    list.innerHTML = "";
    (AppState.data.sounds || []).forEach((sound, i) => {
      const li = document.createElement("li");
      li.innerHTML = `<span class="item-id">${this.esc(sound.id)}</span>
        <span>${this.esc(sound.file || "")}</span>`;
      const actions = document.createElement("span");
      actions.className = "list-actions";
      const editBtn = document.createElement("button");
      editBtn.textContent = I18n.t("common.edit");
      editBtn.onclick = () => this.renderSound(sound, i);
      const delBtn = document.createElement("button");
      delBtn.className = "danger";
      delBtn.textContent = I18n.t("common.delete");
      delBtn.onclick = async () => {
        if (await App.modal(I18n.t("dialog.delete_confirm"))) {
          AppState.data.sounds.splice(i, 1);
          App.markDirty();
          this.renderSoundList();
          App.toast(I18n.t("toast.deleted"));
        }
      };
      actions.append(editBtn, delBtn);
      li.appendChild(actions);
      list.appendChild(li);
    });
    if (!(AppState.data.sounds || []).length) {
      const li = document.createElement("li");
      li.innerHTML = `<span>${I18n.t("sound.none")}</span>`;
      list.appendChild(li);
    }
    this.el("sound-form").innerHTML = "";
    this.el("sound-new").onclick = () => this.renderSound(null, undefined);
  },

  renderSound(sound, index) {
    const f = this.el("sound-form");
    f.innerHTML = `
      <div class="form-card">
        <h3>${sound ? I18n.t("common.edit") : I18n.t("sound.new")}</h3>
        <label>${I18n.t("sound.id")} *</label>
        <input id="s-id" value="${this.esc(sound?.id || "")}" ${sound ? "disabled" : ""}>
        <label>${I18n.t("sound.file")} *</label>
        <div class="texture-field">
          <span id="s-file-name">${this.esc(sound?.file || "—")}</span>
          <button id="s-file-browse" type="button">${I18n.t("common.browse")}</button>
        </div>
        <div class="form-actions">
          <button id="s-save" class="primary">${I18n.t("common.save")}</button>
        </div>
      </div>`;

    let soundFile = sound?.file || "";
    let soundDuration = sound?.duration ?? null;

    this.el("s-file-browse").onclick = async () => {
      try {
        const result = await window.legkoraAPI.pickSound(AppState.currentProject);
        if (result?.ok) {
          soundFile = result.path;
          soundDuration = result.duration ?? null;
          this.el("s-file-name").textContent = result.path;
          App.markDirty();
        } else if (result?.error) {
          App.toast(I18n.t("sound.pick_failed") + " " + result.error);
        }
      } catch (e) {
        App.toast(I18n.t("sound.pick_failed") + " " + e);
      }
    };

    this.el("s-save").onclick = () => {
      const obj = { id: this.el("s-id").value.trim(), file: soundFile };
      if (soundDuration) obj.duration = soundDuration;
      if (!obj.id) { App.toast(I18n.t("sound.id") + "?"); return; }
      if (!obj.file) { App.toast(I18n.t("sound.file") + "?"); return; }
      if (index !== undefined) AppState.data.sounds[index] = obj;
      else AppState.data.sounds.push(obj);
      App.markDirty();
      this.renderSoundList();
      App.toast(I18n.t("toast.saved"));
    };
  },

  renderConfigList() {
    const list = this.el("config-list");
    list.innerHTML = "";
    (AppState.data.config || []).forEach((field, i) => {
      const li = document.createElement("li");
      li.innerHTML = `<span class="item-id">${this.esc(field.key)}</span>
        <span>${this.esc(field.label || "")} (${this.esc(field.type || "string")})</span>`;
      const actions = document.createElement("span");
      actions.className = "list-actions";
      const editBtn = document.createElement("button");
      editBtn.textContent = I18n.t("common.edit");
      editBtn.onclick = () => this.renderConfigField(field, i);
      const delBtn = document.createElement("button");
      delBtn.className = "danger";
      delBtn.textContent = I18n.t("common.delete");
      delBtn.onclick = async () => {
        if (await App.modal(I18n.t("dialog.delete_confirm"))) {
          AppState.data.config.splice(i, 1);
          App.markDirty();
          this.renderConfigList();
          App.toast(I18n.t("toast.deleted"));
        }
      };
      actions.append(editBtn, delBtn);
      li.appendChild(actions);
      list.appendChild(li);
    });
    this.el("config-form").innerHTML = "";
    this.el("config-new").onclick = () => this.renderConfigField(null, undefined);
  },

  renderConfigField(field, index) {
    const f = this.el("config-form");
    f.innerHTML = `
      <div class="form-card">
        <h3>${field ? I18n.t("common.edit") : I18n.t("config.add")}</h3>
        <label>${I18n.t("config.key")} *</label>
        <input id="c-key" value="${this.esc(field?.key || "")}" ${field ? "disabled" : ""}>
        <label>${I18n.t("config.label")}</label>
        <input id="c-label" value="${this.esc(field?.label || "")}">
        <label>${I18n.t("config.type")}</label>
        <select id="c-type">
          ${["string", "number", "boolean", "select"].map(t =>
            `<option value="${t}" ${field?.type === t ? "selected" : ""}>${t}</option>`).join("")}
        </select>
        <label>${I18n.t("config.default")}</label>
        <input id="c-default" value="${this.esc(field?.default ?? "")}">
        <label>${I18n.t("config.min")}</label>
        <input id="c-min" type="number" value="${field?.min ?? ""}">
        <label>${I18n.t("config.max")}</label>
        <input id="c-max" type="number" value="${field?.max ?? ""}">
        <label>${I18n.t("config.options")}</label>
        <input id="c-options" value="${this.esc((field?.options || []).join(","))}">
        <label>${I18n.t("config.tooltip")}</label>
        <input id="c-tooltip" value="${this.esc(field?.tooltip || "")}">
        <div class="form-actions">
          <button id="c-save" class="primary">${I18n.t("common.save")}</button>
        </div>
      </div>`;

    this.addHelp(f.querySelector(".form-card"), "help.config");

    this.el("c-save").onclick = () => {
      const obj = {
        key: this.el("c-key").value.trim(),
        label: this.el("c-label").value.trim(),
        type: this.el("c-type").value,
        default: this.el("c-default").value,
        tooltip: this.el("c-tooltip").value.trim() || undefined,
      };
      const min = this.el("c-min").value, max = this.el("c-max").value;
      if (min !== "") obj.min = parseFloat(min);
      if (max !== "") obj.max = parseFloat(max);
      const opts = this.el("c-options").value.split(",").map(s => s.trim()).filter(Boolean);
      if (opts.length) obj.options = opts;
      if (!obj.key) { App.toast(I18n.t("config.key") + "?"); return; }
      if (index !== undefined) AppState.data.config[index] = obj;
      else AppState.data.config.push(obj);
      App.markDirty();
      this.renderConfigList();
      App.toast(I18n.t("toast.saved"));
    };
  },

  // ============================================================ Metadaten
  renderMetadata() {
    const m = AppState.data.metadata;
    const f = this.el("metadata-form");
    f.innerHTML = `
      <div class="form-card">
        <h3>${I18n.t("tab.metadata")}</h3>
        <label>${I18n.t("metadata.id")} *</label>
        <input id="m-id" value="${this.esc(m.id || "")}">
        <label>${I18n.t("metadata.name")} *</label>
        <input id="m-name" value="${this.esc(m.name || "")}">
        <label>${I18n.t("metadata.author")}</label>
        <input id="m-author" value="${this.esc(m.author || "")}">
        <label>${I18n.t("metadata.description")}</label>
        <textarea id="m-desc" rows="3">${this.esc(m.description || "")}</textarea>
        <label>${I18n.t("metadata.target_versions")}</label>
        <input id="m-versions" value="${this.esc((m.targetVersions || []).join(", "))}">
        <label>${I18n.t("metadata.icon")}</label>
        <div class="icon-field">
          <canvas id="m-icon-preview" width="64" height="64"></canvas>
          <button id="m-icon-edit" type="button">${I18n.t("pixel.edit")}</button>
          <button id="m-icon-template" type="button">${I18n.t("template.button")}</button>
          <button id="m-icon-clear" type="button">${I18n.t("pixel.clear")}</button>
        </div>
        <div class="form-actions">
          <button id="m-save" class="primary">${I18n.t("common.save")}</button>
        </div>
      </div>`;

    const previewCanvas = this.el("m-icon-preview");
    const previewCtx = previewCanvas.getContext("2d");
    previewCtx.imageSmoothingEnabled = false;

    (async () => {
      const icon = m.icon || "";
      if (!icon) return;
      const dataUrl = icon.startsWith("data:")
        ? icon
        : await window.legkoraAPI.loadTexture(AppState.currentProject, icon);
      if (!dataUrl) return;
      const img = new Image();
      img.onload = () => {
        previewCtx.clearRect(0, 0, 64, 64);
        previewCtx.drawImage(img, 0, 0, 64, 64);
      };
      img.src = dataUrl;
    })();

    this.addHelp(f.querySelector(".form-card"), "help.metadata");

    const openIconEditor = (existing) => PixelEditor.open(existing, async (dataUrl) => {
      const result = await window.legkoraAPI.saveTexture(
        AppState.currentProject, "icon", null, dataUrl);
      if (result.ok) {
        m.icon = result.path; // "icon.png"
        previewCtx.clearRect(0, 0, 64, 64);
        const img = new Image();
        img.onload = () => previewCtx.drawImage(img, 0, 0, 64, 64);
        img.src = dataUrl;
        App.markDirty();
        App.toast(I18n.t("toast.icon_updated"));
      }
    });

    this.el("m-icon-edit").onclick = async () => {
      let existing = m.icon || null;
      if (existing && !existing.startsWith("data:")) {
        existing = await window.legkoraAPI.loadTexture(AppState.currentProject, existing);
      }
      openIconEditor(existing);
    };

    this.el("m-icon-template").onclick = () => {
      this.openTemplatePicker("item", openIconEditor);
    };

    this.el("m-icon-clear").onclick = async () => {
      if (m.icon && !m.icon.startsWith("data:")) {
        await window.legkoraAPI.deleteTexture(AppState.currentProject, m.icon);
      }
      previewCtx.clearRect(0, 0, 64, 64);
      m.icon = "";
      App.markDirty();
      App.toast(I18n.t("toast.texture_removed"));
    };

    this.el("m-save").onclick = () => {
      m.id = this.el("m-id").value.trim();
      m.name = this.el("m-name").value.trim();
      m.author = this.el("m-author").value.trim();
      m.description = this.el("m-desc").value;
      m.targetVersions = this.el("m-versions").value
        .split(",").map(s => s.trim()).filter(Boolean);
      App.markDirty();
      App.toast(I18n.t("toast.saved"));
    };
  },
};
