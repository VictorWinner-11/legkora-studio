/* Legkora Studio – Walker: Blockly → Legkora-JSON */

const LegkoraWalker = {
  // Aktionen → { type: "action", action: <name>, params: {...} }
  ACTION_MAP: {
    legkora_sendMessage: { type: "action", name: "sendMessage", params: [{ input: "MESSAGE", key: "message" }] },
    legkora_giveItem: { type: "action", name: "giveItem", params: [{ field: "ITEM", key: "item" }, { field: "COUNT", key: "count" }] },
    legkora_removeItem: { type: "action", name: "removeItem", params: [{ field: "ITEM", key: "item" }, { field: "COUNT", key: "count" }] },
    legkora_placeBlock: { type: "action", name: "placeBlock", params: [{ field: "BLOCK", key: "block" }] },
    legkora_breakBlock: { type: "action", name: "breakBlock", params: [{ field: "BLOCK", key: "block" }] },
    legkora_teleport: { type: "action", name: "teleport", params: [{ input: "X", key: "x" }, { input: "Y", key: "y" }, { input: "Z", key: "z" }] },
    legkora_playSound: {
      type: "action", name: "playSound", params: [
        { computed: (b) => {
            const preset = b.getFieldValue("SOUND");
            return preset === "custom" ? (b.getFieldValue("CUSTOM_SOUND") || "") : preset;
          }, key: "sound" },
        { field: "VOLUME", key: "volume" },
        { field: "PITCH", key: "pitch" },
      ] },
    legkora_giveEffect: { type: "action", name: "giveEffect", params: [{ field: "EFFECT", key: "effect" }, { field: "DURATION", key: "duration" }, { field: "AMPLIFIER", key: "amplifier" }] },
    legkora_strikeLightning: { type: "action", name: "strikeLightning", params: [{ input: "TARGET", key: "target" }] },
    legkora_spawnFirework: { type: "action", name: "spawnFirework", params: [] },
    legkora_setHealth: { type: "action", name: "setHealth", params: [{ input: "HEALTH", key: "health" }] },
    legkora_damage: { type: "action", name: "damage", params: [{ input: "AMOUNT", key: "amount" }] },
    legkora_openInventory: { type: "action", name: "openInventory", params: [{ field: "INVENTORY", key: "inventory" }] },
    legkora_log: { type: "action", name: "log", params: [{ input: "MESSAGE", key: "message" }] },

    // Kontrollen → { type: "control", control: <name>, ... }
    // Skalare Bedingungs-/Zähler-Werte liegen im Loader-Schema auf Top-Level
    // (condition/times/ticks), nur setVariable nutzt params. if: then/else.
    legkora_if: { type: "control", name: "if", params: [{ input: "COND", key: "condition", top: true }], body: "THEN", bodyKey: "then", elseBody: "ELSE", elseKey: "else" },
    legkora_repeat: { type: "control", name: "repeat", params: [{ input: "TIMES", key: "times", top: true }], body: "BODY" },
    legkora_while: { type: "control", name: "while", params: [{ input: "COND", key: "condition", top: true }], body: "BODY" },
    legkora_setVariable: { type: "control", name: "setVariable", params: [{ field: "NAME", key: "name" }, { input: "VALUE", key: "value" }] },
    legkora_wait: { type: "control", name: "wait", params: [{ input: "TICKS", key: "ticks", top: true }] },
    legkora_stop: { type: "control", name: "stop", params: [] },
  },

  REVERSE_ACTION: null, // wird unten befüllt

  toScript(triggerBlock) {
    // Sofort-Baustein: Handlung → Sound (Trigger + playSound in einem Block)
    if (triggerBlock.type === "legkora_sound_trigger") {
      const preset = triggerBlock.getFieldValue("SOUND");
      let sound;
      if (preset === "custom") sound = triggerBlock.getFieldValue("CUSTOM_SOUND") || "";
      else if (preset.startsWith("custom:")) sound = "legkora:" + preset.slice(7);
      else sound = preset;
      return {
        id: triggerBlock.getFieldValue("SCRIPT_ID") || ("sound_" + triggerBlock.id.slice(0, 6)),
        trigger: triggerBlock.getFieldValue("TRIGGER"),
        body: [{
          action: "playSound",
          params: {
            sound,
            volume: Number(triggerBlock.getFieldValue("VOLUME")) || 1,
            pitch: Number(triggerBlock.getFieldValue("PITCH")) || 1,
          },
        }],
      };
    }
    return {
      id: triggerBlock.getFieldValue("SCRIPT_ID") || ("script_" + triggerBlock.id.slice(0, 6)),
      trigger: triggerBlock.getFieldValue("TRIGGER"),
      body: this.walkStatementChain(triggerBlock.getNextBlock()),
    };
  },

  walkStatementChain(block) {
    const out = [];
    while (block) {
      const node = this.walkBlock(block);
      if (node) out.push(node);
      block = block.getNextBlock();
    }
    return out;
  },

  walkBlock(block) {
    if (!block) return null;
    const map = this.ACTION_MAP[block.type];
    if (!map) return null;

    const node = { type: map.type, params: {} };
    if (map.type === "action") node.action = map.name;
    else node.control = map.name;

    for (const p of map.params) {
      if (p.computed) {
        const v = p.computed(block);
        if (p.top) node[p.key] = v; else node.params[p.key] = v;
      } else if (p.field) {
        const v = this.parseLiteral(block.getFieldValue(p.field));
        if (p.top) node[p.key] = v; else node.params[p.key] = v;
      } else if (p.input) {
        const v = block.getInput(p.input)?.connection?.targetBlock();
        const val = v ? this.walkValue(v) : this.parseLiteral("");
        if (p.top) node[p.key] = val; else node.params[p.key] = val;
      }
    }
    if (map.body) {
      const bodyKey = map.bodyKey || "body";
      node[bodyKey] = this.walkStatementChain(block.getInput(map.body)?.connection?.targetBlock());
    }
    if (map.elseBody) {
      const elseBlock = block.getInput(map.elseBody)?.connection?.targetBlock();
      node[map.elseKey || "else"] = elseBlock ? this.walkStatementChain(elseBlock) : [];
    }
    return node;
  },

  walkValue(block) {
    if (!block) return null;
    switch (block.type) {
      case "legkora_literal":
        return { kind: "literal", value: this.parseLiteral(block.getFieldValue("VALUE")) };
      case "legkora_variable":
        return { kind: "variable", name: block.getFieldValue("NAME") };
      case "legkora_config":
        return { kind: "config", key: block.getFieldValue("NAME") };
      case "legkora_playerProperty":
        return { kind: "playerProperty", property: block.getFieldValue("PROP") };
      case "legkora_worldProperty":
        return { kind: "worldProperty", property: block.getFieldValue("PROP") };
      case "legkora_random": {
        const min = block.getInput("MIN")?.connection?.targetBlock();
        const max = block.getInput("MAX")?.connection?.targetBlock();
        return { kind: "random",
          min: min ? this.walkValue(min) : { kind: "literal", value: 0 },
          max: max ? this.walkValue(max) : { kind: "literal", value: 100 } };
      }
      case "legkora_math":
      case "legkora_compare":
      case "legkora_logic": {
        const left = block.getInput("LEFT")?.connection?.targetBlock();
        const right = block.getInput("RIGHT")?.connection?.targetBlock();
        return { kind: block.type === "legkora_math" ? "math"
            : block.type === "legkora_compare" ? "compare" : "logic",
          op: block.getFieldValue("OP"),
          left: left ? this.walkValue(left) : null,
          right: right ? this.walkValue(right) : null };
      }
      case "legkora_not": {
        // Loader kennt kein eigenes "not"-kind → logic mit op "not" (nutzt left)
        const v = block.getInput("VALUE")?.connection?.targetBlock();
        return { kind: "logic", op: "not",
          left: v ? this.walkValue(v) : null,
          right: null };
      }
      case "legkora_call":
        // Loader: { kind: "call", function: <name>, params: {...} }
        return { kind: "call", function: block.getFieldValue("FUNCTION"), params: {} };
      default:
        return { kind: "literal", value: String(block.getFieldValue("VALUE") ?? "") };
    }
  },

  parseLiteral(v) {
    if (v === "true") return true;
    if (v === "false") return false;
    if (v === "" || v === null || v === undefined) return "";
    const n = Number(v);
    return Number.isFinite(n) && String(n) === v ? n : String(v);
  },
};

LegkoraWalker.REVERSE_ACTION = Object.fromEntries(
  Object.entries(LegkoraWalker.ACTION_MAP).map(([block, m]) => [m.name, block]));
