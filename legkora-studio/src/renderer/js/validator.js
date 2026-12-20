/* Legkora Studio - Validator (Regeln analog Legkora-Loader 7.14) */


// Unterstuetzt beide Rezept-Formate (Flat-String oder Objekt {item,count})
function getRecipeResult(recipe) {
  if (typeof recipe.result === "string") return { item: recipe.result, count: recipe.count ?? 1 };
  if (recipe.result && typeof recipe.result === "object") return { item: recipe.result.item ?? recipe.result.id ?? null, count: recipe.result.count ?? recipe.count ?? 1 };
  return { item: null, count: 1 };
}
const LegkoraValidator = {
  validate(legkora) {
    const problems = [];
    const add = (severity, path, message) => problems.push({ severity, path, message });

    // ---------------- Metadaten
    const m = legkora.metadata || {};
    if (!m.id || !/^[a-z0-9_]+$/.test(m.id)) {
      add("error", "metadata.id", "Mod-ID fehlt oder ungültig (nur a-z, 0-9, _).");
    }
    if (!m.name) add("error", "metadata.name", "Mod-Name fehlt.");
    if (!Array.isArray(m.targetVersions) || m.targetVersions.length === 0) {
      add("warning", "metadata.targetVersions", "Keine Zielversionen angegeben.");
    }

    // ---------------- IDs eindeutig halten
    const itemIds = new Set();
    for (const [i, item] of (legkora.items || []).entries()) {
      const p = `items[${i}]`;
      if (!item.id || !/^[a-z0-9_]+$/.test(item.id)) {
        add("error", p + ".id", "Item-ID fehlt oder ungültig.");
      } else if (itemIds.has(item.id)) {
        add("error", p + ".id", `Doppelte Item-ID "${item.id}".`);
      } else {
        itemIds.add(item.id);
      }
      if (!item.name) add("warning", p + ".name", `Item "${item.id}" hat keinen Namen.`);
      if (!item.texture) add("warning", p + ".texture", `Item "${item.id}" hat keine Textur.`);
      if (item.maxStack !== undefined && (item.maxStack < 1 || item.maxStack > 99)) {
        add("error", p + ".maxStack", `Ungültige Stapelgröße bei "${item.id}".`);
      }
    }

    const blockIds = new Set();
    for (const [i, block] of (legkora.blocks || []).entries()) {
      const p = `blocks[${i}]`;
      if (!block.id || !/^[a-z0-9_]+$/.test(block.id)) {
        add("error", p + ".id", "Block-ID fehlt oder ungültig.");
      } else if (blockIds.has(block.id)) {
        add("error", p + ".id", `Doppelte Block-ID "${block.id}".`);
      } else {
        blockIds.add(block.id);
      }
      if (!block.name) add("warning", p + ".name", `Block "${block.id}" hat keinen Namen.`);
      if (!block.texture) add("warning", p + ".texture", `Block "${block.id}" hat keine Textur.`);
      if (block.hardness !== undefined && block.hardness < 0) {
        add("error", p + ".hardness", `Negative Härte bei "${block.id}".`);
      }
    }

    // ---------------- Rezepte
    for (const [i, recipe] of (legkora.recipes || []).entries()) {
      const p = `recipes[${i}]`;
      const res = getRecipeResult(recipe);
      if (!res.item) add("error", p + ".result", "Rezept ohne Ergebnis-Item.");
      else if (!res.item.startsWith("minecraft:") && !itemIds.has(res.item)) {
        add("error", p + ".result", `Ergebnis-Item "${res.item}" existiert nicht.`);
      }
      if (recipe.type === "shaped") {
        const pattern = recipe.pattern || [];
        if (pattern.length !== 3 || pattern.some(r => (r || "").length !== 3)) {
          add("error", p + ".pattern", "Muster muss 3×3 sein.");
        }
        const letters = new Set((pattern.join("").match(/[A-I]/g) || []));
        for (const l of letters) {
          if (!recipe.key || !recipe.key[l]) {
            add("error", p + ".key", `Muster-Buchstabe "${l}" hat kein Item in key.`);
          }
        }
        if (recipe.key) {
          for (const l of Object.keys(recipe.key)) {
            if (!letters.has(l)) add("warning", p + ".key", `key["${l}"] wird im Muster nicht benutzt.`);
          }
        }
      } else if (recipe.type === "shapeless") {
        if (!Array.isArray(recipe.shapeless) || !recipe.shapeless.length) {
          add("error", p + ".shapeless", "Shapeless-Rezept ohne Zutaten.");
        }
      }
    }

    // ---------------- Config
    const configKeys = new Set();
    for (const [i, field] of (legkora.config || []).entries()) {
      const p = `config[${i}]`;
      if (!field.key || !/^[a-zA-Z0-9_]+$/.test(field.key)) {
        add("error", p + ".key", "Config-Schlüssel fehlt oder ungültig.");
      } else if (configKeys.has(field.key)) {
        add("error", p + ".key", `Doppelter Config-Schlüssel "${field.key}".`);
      } else {
        configKeys.add(field.key);
      }
    }

    // ---------------- Skripte (Trigger-Namen wie im Loader)
    const KNOWN_TRIGGERS = new Set([
      "onPlayerJoin", "onPlayerLeave", "onPlayerDeath", "onBlockBreak",
      "onBlockPlace", "onRightClick", "onItemUse", "onChat", "onTick", "onDamageTaken",
    ]);
    const scriptIds = new Set();
    for (const [i, script] of (legkora.scripts || []).entries()) {
      const p = `scripts[${i}]`;
      if (!script.id) add("error", p + ".id", "Skript ohne ID.");
      else if (scriptIds.has(script.id)) add("error", p + ".id", `Doppelte Skript-ID "${script.id}".`);
      else scriptIds.add(script.id);
      if (!script.trigger) add("error", p + ".trigger", `Skript "${script.id}" ohne Trigger.`);
      else if (!KNOWN_TRIGGERS.has(script.trigger)) {
        add("error", p + ".trigger", `Unbekannter Trigger "${script.trigger}".`);
      }
      if (!Array.isArray(script.body) || !script.body.length) {
        add("error", p + ".body", `Skript "${script.id}" hat keine Blöcke.`);
      }
      this.validateBody(script.body || [], p, configKeys, itemIds, add);
    }

    return problems;
  },

  validateBody(body, path, configKeys, itemIds, add) {
    for (const [i, node] of body.entries()) {
      const p = `${path}.body[${i}]`;
      if (typeof node !== "object" || node === null) {
        add("error", p, "Block ist kein Objekt."); continue;
      }
      // Loader-Schema: { type: "action", action: <name>, params } bzw.
      // { type: "control", control: <name>, condition/times/ticks, then/else/body }
      const name = node.action || node.control || node.name;
      const type = node.type || (node.action ? "action" : node.control ? "control" : null);
      if (!name) { add("error", p, "Leerer Aktions-/Kontroll-Knoten."); continue; }
      if (type === "action") {
        const params = node.params || {};
        const hasVal = (k) => params[k] !== undefined && params[k] !== null && params[k] !== "";
        if (name === "sendMessage" && !hasVal("message")) {
          add("error", p + ".message", "sendMessage ohne Text (message fehlt).");
        }
        if ((name === "giveItem" || name === "removeItem")) {
          if (!hasVal("item")) add("error", p + ".item", `${name} ohne Item.`);
          if (!hasVal("count")) add("error", p + ".count", `${name} ohne Anzahl.`);
        }
        if (name === "strikeLightning" && !hasVal("target")
            && !hasVal("x") && !hasVal("y") && !hasVal("z")) {
          add("error", p + ".target", "strikeLightning ohne Ziel (target oder x/y/z).");
        }
        if (name === "setVariable") {
          const nm = params.name;
          if (typeof nm !== "string" || !nm.trim()) {
            add("error", p + ".name", "setVariable ohne Variablenname (params.name als Text).");
          }
          if (!hasVal("value")) add("error", p + ".value", "setVariable ohne Wert.");
        }
        if (name === "setHealth" && !hasVal("value")) {
          add("error", p + ".value", "setHealth ohne Wert.");
        }
        if ((name === "giveItem" || name === "removeItem") && node.params?.item) {
          const item = typeof node.params.item === "object"
            ? node.params.item?.value : node.params.item;
          if (item && !String(item).startsWith("minecraft:") && !itemIds.has(String(item))) {
            add("warning", p + ".item", `Item "${item}" ist nicht definiert.`);
          }
        }
      } else if (type === "control") {
        const hasTop = (v) => v !== undefined && v !== null && v !== "";
        if (name === "if" && !hasTop(node.condition)) {
          add("error", p + ".condition", "if ohne Bedingung.");
        }
        if (name === "while" && !hasTop(node.condition)) {
          add("error", p + ".condition", "while ohne Bedingung.");
        }
        if (name === "repeat" && !hasTop(node.times)) {
          add("error", p + ".times", "repeat ohne Anzahl (times).");
        }
        if (name === "wait" && !hasTop(node.ticks)) {
          add("error", p + ".ticks", "wait ohne Ticks.");
        }
        if (name === "if" && !(Array.isArray(node.then) && node.then.length)) {
          add("warning", p + ".then", "if hat keinen Then-Block.");
        }
        // then/else bzw. body rekursiv prüfen
        for (const key of ["then", "else", "body"]) {
          if (Array.isArray(node[key])) {
            this.validateBody(node[key], `${p}.${key}`, configKeys, itemIds, add);
          }
        }
      } else {
        add("error", p, "Block ohne type/action/control (Loader-Schema verletzt).");
      }
      if (name === "setVariable" && node.params?.config) {
        add("warning", p, "setVariable sollte keine Config-Felder schreiben.");
      }
    }
  },
};
