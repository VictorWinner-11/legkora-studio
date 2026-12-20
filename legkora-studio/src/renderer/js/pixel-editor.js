/* Legkora Studio - 16×16 Pixel-Editor für Minecraft-Texturen */

const PixelEditor = {
  size: 16,
  pixels: null,          // pixels[y][x] = {r,g,b,a} | null
  currentColor: { r: 0, g: 0, b: 0, a: 255 },
  bgColor: { r: 255, g: 255, b: 255, a: 255 },
  currentTool: "pen",
  isDrawing: false,
  lineStart: null,
  rectStart: null,
  history: [],
  historyIndex: -1,
  scale: 24,
  showGrid: true,
  displayCanvas: null,
  displayCtx: null,
  previewCanvas: null,
  previewCtx: null,
  onSave: null,
  _initialized: false,

  PALETTE: [
    "#000000", "#ffffff", "#7f7f7f", "#c3c3c3",
    "#880015", "#ed1c24", "#ff7f27", "#fff200",
    "#22b14c", "#00a2e8", "#3f48cc", "#a349a4",
    "#b97a57", "#ffaec9", "#ffc90e", "#efe4b0",
    "#b5e61d", "#99d9ea", "#7092be", "#c8bfe7",
  ],

  // Schwarz-weiße Vektor-Icons (SVG, 16×16)
  ICON: {
    pen: '<svg width="14" height="14" viewBox="0 0 16 16"><path d="M11 1l4 4-8.5 8.5L2 15l1.5-4.5L11 1z" fill="currentColor"/></svg>',
    eraser: '<svg width="14" height="14" viewBox="0 0 16 16"><path d="M9 2l5 5-6 6H5l-3-3 7-8z" fill="none" stroke="currentColor" stroke-width="1.5"/><path d="M2 14h12" stroke="currentColor" stroke-width="1.5"/></svg>',
    fill: '<svg width="14" height="14" viewBox="0 0 16 16"><path d="M8 2l5 5-5 5-5-5 5-5z" fill="none" stroke="currentColor" stroke-width="1.5"/><path d="M13.5 10c1 1.5 1.5 2.5 1.5 3.2 0 .9-.7 1.8-1.5 1.8s-1.5-.9-1.5-1.8c0-.7.5-1.7 1.5-3.2z" fill="currentColor"/></svg>',
    eyedropper: '<svg width="14" height="14" viewBox="0 0 16 16"><path d="M10 2l4 4-7 7H4l-2 1 1-2V9l7-7z" fill="none" stroke="currentColor" stroke-width="1.5"/></svg>',
    line: '<svg width="14" height="14" viewBox="0 0 16 16"><path d="M2 14L14 2" stroke="currentColor" stroke-width="1.5"/></svg>',
    rect: '<svg width="14" height="14" viewBox="0 0 16 16"><rect x="2" y="3" width="12" height="10" fill="none" stroke="currentColor" stroke-width="1.5"/></svg>',
    undo: '<svg width="14" height="14" viewBox="0 0 16 16"><path d="M6 3L2 7l4 4" fill="none" stroke="currentColor" stroke-width="1.5"/><path d="M2 7h7a4 4 0 010 8H5" fill="none" stroke="currentColor" stroke-width="1.5"/></svg>',
    redo: '<svg width="14" height="14" viewBox="0 0 16 16"><path d="M10 3l4 4-4 4" fill="none" stroke="currentColor" stroke-width="1.5"/><path d="M14 7H7a4 4 0 000 8h4" fill="none" stroke="currentColor" stroke-width="1.5"/></svg>',
    grid: '<svg width="14" height="14" viewBox="0 0 16 16"><path d="M5.5 1v14M10.5 1v14M1 5.5h14M1 10.5h14" stroke="currentColor" stroke-width="1.2"/></svg>',
    trash: '<svg width="14" height="14" viewBox="0 0 16 16"><path d="M3 4h10M6 4V2h4v2M4 4l1 11h6l1-11M6.5 7v5M9.5 7v5" fill="none" stroke="currentColor" stroke-width="1.3"/></svg>',
    edit: '<svg width="12" height="12" viewBox="0 0 16 16"><path d="M11 1l4 4-8.5 8.5L2 15l1.5-4.5L11 1z" fill="currentColor"/></svg>',
  },

  init() {
    if (this._initialized) return;
    this._initialized = true;
    this.buildModal();

    const disp = this.displayCanvas;
    disp.width = this.size * this.scale;
    disp.height = this.size * this.scale;
    disp.addEventListener("mousedown", (e) => this.onMouseDown(e));
    disp.addEventListener("mousemove", (e) => this.onMouseMove(e));
    window.addEventListener("mouseup", () => this.onMouseUp());
    disp.addEventListener("contextmenu", (e) => e.preventDefault());

    document.addEventListener("keydown", (e) => {
      if (document.getElementById("pixel-editor-modal").hidden) return;
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "z") { e.preventDefault(); this.undo(); }
      else if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "y") { e.preventDefault(); this.redo(); }
      else if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "s") { e.preventDefault(); this.save(); }
      else if (e.key === "Escape") this.cancel();
      else if (e.key.toLowerCase() === "p") this.setTool("pen");
      else if (e.key.toLowerCase() === "e") this.setTool("eraser");
      else if (e.key.toLowerCase() === "f") this.setTool("fill");
      else if (e.key.toLowerCase() === "i") this.setTool("eyedropper");
      else if (e.key.toLowerCase() === "l") this.setTool("line");
      else if (e.key.toLowerCase() === "r") this.setTool("rect");
      else if (e.key.toLowerCase() === "g") this.toggleGrid();
    });
  },

  buildModal() {
    const modal = document.createElement("div");
    modal.id = "pixel-editor-modal";
    modal.className = "modal-overlay";
    modal.hidden = true;
    modal.innerHTML = `
      <div class="modal">
        <h3>${I18n.t("pixel.title")}</h3>
        <div class="pe-layout">
          <div>
            <canvas id="pe-display"></canvas>
          </div>
          <div id="pe-side">
            <p>${I18n.t("pixel.preview")}</p>
            <canvas id="pe-preview" width="16" height="16"></canvas>
            <div class="pe-controls">
              <label>${I18n.t("pixel.fg")}</label><input type="color" id="pe-fg" value="#000000">
              <label>${I18n.t("pixel.bg")}</label><input type="color" id="pe-bg" value="#ffffff">
              <label>${I18n.t("pixel.alpha")}</label><input type="range" id="pe-alpha" min="0" max="255" value="255" style="width:90px">
            </div>
            <div id="pe-palette"></div>
            <div class="pe-tools">
              <button data-tool="pen" title="Stift (P)">${this.ICON.pen} ${I18n.t("tool.pen")}</button>
              <button data-tool="eraser" title="Radierer (E)">${this.ICON.eraser} ${I18n.t("tool.eraser")}</button>
              <button data-tool="fill" title="Füllen (F)">${this.ICON.fill} ${I18n.t("tool.fill")}</button>
              <button data-tool="eyedropper" title="Pipette (I)">${this.ICON.eyedropper} ${I18n.t("tool.eyedropper")}</button>
              <button data-tool="line" title="Linie (L)">${this.ICON.line} ${I18n.t("tool.line")}</button>
              <button data-tool="rect" title="Rechteck (R)">${this.ICON.rect} ${I18n.t("tool.rect")}</button>
            </div>
            <div class="pe-controls">
              <button id="pe-undo" title="Undo (Strg+Z)">${this.ICON.undo}</button>
              <button id="pe-redo" title="Redo (Strg+Y)">${this.ICON.redo}</button>
              <button id="pe-grid" title="Raster (G)">${this.ICON.grid}</button>
              <button id="pe-clear" class="danger" title="${I18n.t("pixel.clear_all")}>${this.ICON.trash}</button>
            </div>
          </div>
        </div>
        <div class="pe-footer">
          <button id="pe-cancel">${I18n.t("common.cancel")}</button>
          <button id="pe-save" class="primary">${I18n.t("common.save")}</button>
        </div>
      </div>
    `;
    document.body.appendChild(modal);

    this.displayCanvas = document.getElementById("pe-display");
    this.displayCtx = this.displayCanvas.getContext("2d");
    this.displayCtx.imageSmoothingEnabled = false;
    this.previewCanvas = document.getElementById("pe-preview");
    this.previewCtx = this.previewCanvas.getContext("2d");
    this.previewCtx.imageSmoothingEnabled = false;

    // Palette
    const pal = document.getElementById("pe-palette");
    this.PALETTE.forEach(hex => {
      const sw = document.createElement("div");
      sw.className = "pe-swatch";
      sw.style.background = hex;
      sw.onclick = () => this.setForeground(hex);
      pal.appendChild(sw);
    });

    // Tools
    modal.querySelectorAll("[data-tool]").forEach(btn => {
      btn.onclick = () => this.setTool(btn.dataset.tool);
    });
    this.setTool("pen");

    // Farb-Inputs
    document.getElementById("pe-fg").oninput = (e) =>
      this.currentColor = { ...this.hexToRgb(e.target.value), a: this.currentColor.a };
    document.getElementById("pe-bg").oninput = (e) =>
      this.bgColor = { ...this.hexToRgb(e.target.value), a: 255 };
    document.getElementById("pe-alpha").oninput = (e) =>
      this.currentColor = { ...this.currentColor, a: parseInt(e.target.value) };

    document.getElementById("pe-undo").onclick = () => this.undo();
    document.getElementById("pe-redo").onclick = () => this.redo();
    document.getElementById("pe-grid").onclick = () => this.toggleGrid();
    document.getElementById("pe-clear").onclick = () => {
      this.pixels = this.emptyPixels();
      this.pushHistory(); this.redraw();
    };
    document.getElementById("pe-close")?.addEventListener("click", () => this.cancel());
    document.getElementById("pe-cancel").onclick = () => this.cancel();
    document.getElementById("pe-save").onclick = () => this.save();
  },

  open(existingDataUrl, onSave) {
    this.onSave = onSave;
    this.pixels = this.emptyPixels();
    this.history = []; this.historyIndex = -1;
    if (existingDataUrl) this.loadFromDataUrl(existingDataUrl);
    this.pushHistory();
    document.getElementById("pixel-editor-modal").hidden = false;
    this.redraw();
  },

  close() { document.getElementById("pixel-editor-modal").hidden = true; },

  cancel() { this.close(); this.onSave = null; },

  save() {
    if (this.onSave) {
      const cb = this.onSave;
      this.onSave = null;
      this.close();
      cb(this.toDataUrl());
    }
  },

  // ---------------------------------------------------------- Pixel-Daten
  emptyPixels() {
    return Array.from({ length: this.size }, () => Array(this.size).fill(null));
  },

  clonePixels(src) {
    return src.map(row => row.map(p => p ? { ...p } : null));
  },

  pushHistory() {
    this.history = this.history.slice(0, this.historyIndex + 1);
    this.history.push(this.clonePixels(this.pixels));
    if (this.history.length > 50) this.history.shift();
    this.historyIndex = this.history.length - 1;
  },

  undo() {
    if (this.historyIndex > 0) {
      this.historyIndex--;
      this.pixels = this.clonePixels(this.history[this.historyIndex]);
      this.redraw();
    }
  },

  redo() {
    if (this.historyIndex < this.history.length - 1) {
      this.historyIndex++;
      this.pixels = this.clonePixels(this.history[this.historyIndex]);
      this.redraw();
    }
  },

  // ---------------------------------------------------------- Eingabe
  eventToPixel(e) {
    const rect = this.displayCanvas.getBoundingClientRect();
    const x = Math.floor((e.clientX - rect.left) / (rect.width / this.size));
    const y = Math.floor((e.clientY - rect.top) / (rect.height / this.size));
    return { x, y };
  },

  onMouseDown(e) {
    const { x, y } = this.eventToPixel(e);
    if (x < 0 || y < 0 || x >= this.size || y >= this.size) return;
    const color = e.button === 2 ? this.bgColor : this.currentColor;

    if (this.currentTool === "eyedropper") {
      const p = this.pixels[y][x];
      if (p) {
        const hex = this.rgbToHex(p);
        this.setForeground(hex);
        document.getElementById("pe-fg").value = hex;
        document.getElementById("pe-alpha").value = p.a;
        this.currentColor = { ...p };
      }
      return;
    }

    this.isDrawing = true;
    if (this.currentTool === "fill") {
      this.floodFill(x, y, color);
      this.pushHistory(); this.redraw();
      this.isDrawing = false;
    } else if (this.currentTool === "line" || this.currentTool === "rect") {
      this.lineStart = { x, y };
      this.rectStart = { x, y };
    } else {
      this.drawPixel(x, y, color);
      this.redraw();
    }
  },

  onMouseMove(e) {
    const { x, y } = this.eventToPixel(e);
    if (this.isDrawing) {
      if (this.currentTool === "pen") {
        this.drawPixel(x, y, this.currentColor);
      } else if (this.currentTool === "eraser") {
        this.drawPixel(x, y, null);
      }
    }
    this.redraw((x >= 0 && y >= 0 && x < this.size && y < this.size) ? { x, y } : null);
  },

  onMouseUp() {
    if (!this.isDrawing) return;
    if (this.currentTool === "line" && this.lineStart) {
      this.drawLine(this.lineStart.x, this.lineStart.y, this._lastX ?? this.lineStart.x,
        this._lastY ?? this.lineStart.y, this.currentColor);
    } else if (this.currentTool === "rect" && this.rectStart) {
      this.drawRect(this.rectStart.x, this.rectStart.y, this._lastX ?? this.rectStart.x,
        this._lastY ?? this.rectStart.y, this.currentColor);
    }
    this.lineStart = this.rectStart = null;
    this._lastX = this._lastY = null;
    this.isDrawing = false;
    this.pushHistory();
    this.redraw();
  },

  // ---------------------------------------------------------- Zeichnen
  drawPixel(x, y, color) {
    if (x < 0 || y < 0 || x >= this.size || y >= this.size) return;
    this.pixels[y][x] = color ? { ...color } : null;
    this._lastX = x; this._lastY = y;
  },

  drawLine(x0, y0, x1, y1, color) {
    // Bresenham
    let dx = Math.abs(x1 - x0), dy = Math.abs(y1 - y0);
    const sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1;
    let err = dx - dy;
    while (true) {
      this.drawPixel(x0, y0, color);
      if (x0 === x1 && y0 === y1) break;
      const e2 = 2 * err;
      if (e2 > -dy) { err -= dy; x0 += sx; }
      if (e2 < dx) { err += dx; y0 += sy; }
    }
  },

  drawRect(x0, y0, x1, y1, color) {
    const [lx, hx] = [Math.min(x0, x1), Math.max(x0, x1)];
    const [ly, hy] = [Math.min(y0, y1), Math.max(y0, y1)];
    for (let x = lx; x <= hx; x++) {
      this.drawPixel(x, ly, color);
      this.drawPixel(x, hy, color);
    }
    for (let y = ly; y <= hy; y++) {
      this.drawPixel(lx, y, color);
      this.drawPixel(hx, y, color);
    }
  },

  floodFill(x, y, color) {
    const target = this.pixels[y][x];
    if (this.colorEquals(target, color.a === 0 ? null : color)) return;
    const stack = [[x, y]];
    while (stack.length) {
      const [cx, cy] = stack.pop();
      if (cx < 0 || cy < 0 || cx >= this.size || cy >= this.size) continue;
      if (!this.colorEquals(this.pixels[cy][cx], target)) continue;
      this.pixels[cy][cx] = color.a === 0 ? null : { ...color };
      stack.push([cx + 1, cy], [cx - 1, cy], [cx, cy + 1], [cx, cy - 1]);
    }
  },

  colorEquals(a, b) {
    if (a === b) return true;
    if (!a || !b) return false;
    return a.r === b.r && a.g === b.g && a.b === b.b && a.a === b.a;
  },

  // ---------------------------------------------------------- Rendering
  redraw(hoverPos) {
    if (!this.displayCtx) return;
    const ctx = this.displayCtx;
    const s = this.scale, n = this.size;
    ctx.imageSmoothingEnabled = false;

    // Schachbrett-Hintergrund
    for (let y = 0; y < n; y++) {
      for (let x = 0; x < n; x++) {
        ctx.fillStyle = (x + y) % 2 === 0 ? "#e9e9e9" : "#dcdcdc";
        ctx.fillRect(x * s, y * s, s, s);
      }
    }
    // Pixel
    for (let y = 0; y < n; y++) {
      for (let x = 0; x < n; x++) {
        const p = this.pixels[y][x];
        if (!p) continue;
        ctx.fillStyle = `rgba(${p.r},${p.g},${p.b},${p.a / 255})`;
        ctx.fillRect(x * s, y * s, s, s);
      }
    }
    // Raster
    if (this.showGrid) {
      ctx.strokeStyle = "rgba(255,255,255,0.08)";
      ctx.lineWidth = 1;
      for (let i = 0; i <= n; i++) {
        ctx.beginPath(); ctx.moveTo(i * s, 0); ctx.lineTo(i * s, n * s); ctx.stroke();
        ctx.beginPath(); ctx.moveTo(0, i * s); ctx.lineTo(n * s, i * s); ctx.stroke();
      }
    }
    // Hover
    if (hoverPos) {
      ctx.strokeStyle = "rgba(123,92,255,0.9)";
      ctx.lineWidth = 2;
      ctx.strokeRect(hoverPos.x * s + 1, hoverPos.y * s + 1, s - 2, s - 2);
    }

    // Preview
    const pv = this.previewCtx;
    pv.clearRect(0, 0, this.size, this.size);
    for (let y = 0; y < n; y++) {
      for (let x = 0; x < n; x++) {
        const p = this.pixels[y][x];
        if (!p) continue;
        pv.fillStyle = `rgba(${p.r},${p.g},${p.b},${p.a / 255})`;
        pv.fillRect(x, y, 1, 1);
      }
    }
  },

  toggleGrid() { this.showGrid = !this.showGrid; this.redraw(); },

  setTool(tool) {
    this.currentTool = tool;
    document.querySelectorAll("#pixel-editor-modal [data-tool]").forEach(b =>
      b.classList.toggle("selected", b.dataset.tool === tool));
  },

  setForeground(hex) {
    this.currentColor = { ...this.hexToRgb(hex), a: this.currentColor.a };
    const fg = document.getElementById("pe-fg");
    if (fg) fg.value = hex;
  },

  // ---------------------------------------------------------- Import / Export
  toDataUrl() {
    const canvas = document.createElement("canvas");
    canvas.width = this.size; canvas.height = this.size;
    const ctx = canvas.getContext("2d");
    const img = ctx.createImageData(this.size, this.size);
    for (let y = 0; y < this.size; y++) {
      for (let x = 0; x < this.size; x++) {
        const p = this.pixels[y][x];
        const idx = (y * this.size + x) * 4;
        img.data[idx] = p?.r ?? 0;
        img.data[idx + 1] = p?.g ?? 0;
        img.data[idx + 2] = p?.b ?? 0;
        img.data[idx + 3] = p?.a ?? 0;
      }
    }
    ctx.putImageData(img, 0, 0);
    return canvas.toDataURL("image/png");
  },

  loadFromDataUrl(dataUrl) {
    const img = new Image();
    img.onload = () => {
      const canvas = document.createElement("canvas");
      canvas.width = this.size; canvas.height = this.size;
      const ctx = canvas.getContext("2d");
      ctx.imageSmoothingEnabled = false;
      ctx.drawImage(img, 0, 0, this.size, this.size);
      const data = ctx.getImageData(0, 0, this.size, this.size).data;
      for (let y = 0; y < this.size; y++) {
        for (let x = 0; x < this.size; x++) {
          const idx = (y * this.size + x) * 4;
          const a = data[idx + 3];
          this.pixels[y][x] = a === 0 ? null
            : { r: data[idx], g: data[idx + 1], b: data[idx + 2], a };
        }
      }
      this.redraw();
    };
    img.src = dataUrl;
  },

  hexToRgb(hex) {
    const m = hex.replace("#", "");
    return {
      r: parseInt(m.slice(0, 2), 16) || 0,
      g: parseInt(m.slice(2, 4), 16) || 0,
      b: parseInt(m.slice(4, 6), 16) || 0,
      a: 255,
    };
  },

  rgbToHex(c) {
    const h = (v) => Math.max(0, Math.min(255, v)).toString(16).padStart(2, "0");
    return "#" + h(c.r) + h(c.g) + h(c.b);
  },
};
