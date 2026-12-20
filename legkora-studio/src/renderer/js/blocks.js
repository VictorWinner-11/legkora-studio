/* Legkora Studio – Blockly-Blockdefinitionen */

const COLOR_TRIGGER = 120;
const COLOR_ACTION = 20;
const COLOR_CONTROL = 200;
const COLOR_VALUE = 300;
const COLOR_LOGIC = 260;

// Trigger-Namen exakt wie im Legkora-Loader (EventDispatcher)
const TRIGGERS = [
  ["onPlayerJoin", "onPlayerJoin"], ["onPlayerLeave", "onPlayerLeave"],
  ["onPlayerDeath", "onPlayerDeath"], ["onBlockBreak", "onBlockBreak"],
  ["onBlockPlace", "onBlockPlace"], ["onRightClick", "onRightClick"],
  ["onItemUse", "onItemUse"], ["onChat", "onChat"],
  ["onTick", "onTick"], ["onDamageTaken", "onDamageTaken"],
];

function B(name, color, message, args, extra) {
  return { name, color, message, args, extra };
}

const LegkoraBlocks = {
  defineAll() {
    const defs = this.blockDefs();
    for (const d of defs) {
      Blockly.Blocks[d.name] = {
        init() {
          this.jsonInit({
            type: d.name,
            message0: d.message,
            args0: d.args || [],
            colour: d.color,
            previousStatement: d.previous === undefined ? (d.hat ? null : true) : d.previous,
            nextStatement: d.next === undefined ? !d.hat : d.next,
            output: d.output || null,
            inputsInline: d.inline !== undefined ? d.inline : true,
            tooltip: d.name,
          });
          // Shadow-Blöcke für Pflicht-Inputs (nie leere Buchsen)
          for (const a of d.args || []) {
            if (a.type === "input_value" && a.shadow) {
              try {
                const dom = Blockly.utils.xml.textToDom(a.shadow);
                this.getInput(a.name).connection.setShadowDom(dom);
              } catch (e) { /* Shadow optional */ }
            }
          }
          if (d.hat) this.setNextStatement(true);
        },
      };
    }
  },

  blockDefs() {
    const dropdown = (name, options) => ({ type: "field_dropdown", name, options });
    const text = (name) => ({ type: "field_input", name, text: "" });
    const number = (name, value = 0) => ({ type: "field_number", name, value, precision: 1 });
    const valueIn = (name, check = "Value", shadow) => ({ type: "input_value", name, check, shadow });

    // Shadow-XML: Standard-Blöcke für leere Buchsen
    const lit = (v) => `<shadow type="legkora_literal"><field name="VALUE">${v}</field></shadow>`;
    const cmpTrue = () => lit("true");
    const callTarget = () => `<shadow type="legkora_call"><field name="FUNCTION">getTargetBlockPos</field></shadow>`;

    // Sound-Auswahl: Vanilla-Sounds + eigene Disk-Sounds des Projekts + frei
    const soundOptions = () => {
      const own = (window.AppState?.data?.sounds || [])
        .map(s => ["🎵 " + s.id, "custom:" + s.id]);
      return [
        ["note pling", "block.note_block.pling"],
        ["note harp", "block.note_block.harp"],
        ["note bell", "block.note_block.bell"],
        ["level up", "entity.player.levelup"],
        ["xp pickup", "entity.experience_orb.pickup"],
        ["explode", "entity.generic.explode"],
        ["anvil", "block.anvil.use"],
        ["bell", "block.bell.use"],
        ["dragon growl", "entity.ender_dragon.growl"],
        ["thunder", "entity.lightning_bolt.thunder"],
        ["portal", "block.portal.ambient"],
        ["chest open", "block.chest.open"],
        ["creeper hiss", "entity.creeper.primed"],
        ...own,
        ["custom…", "custom"],
      ];
    };
    const soundArgs = () => [
      dropdown("SOUND", soundOptions()),
      text("CUSTOM_SOUND"),
      { type: "field_number", name: "VOLUME", value: 1, precision: 0.1, min: 0 },
      { type: "field_number", name: "PITCH", value: 1, precision: 0.1, min: 0 },
    ];

    return [
      // ---------------- Trigger (Hut, 1)
      B("legkora_trigger", COLOR_TRIGGER, "trigger %1 id %2", [dropdown("TRIGGER", TRIGGERS),
        text("SCRIPT_ID")], { hat: true, previous: null }),

      // Sofort-Baustein: Handlung → Sound (alles in einem Block)
      B("legkora_sound_trigger", COLOR_TRIGGER, "when %1 play sound %2 custom %3 vol %4 pitch %5",
        [dropdown("TRIGGER", TRIGGERS), ...soundArgs()],
        { hat: true, previous: null }),

      // ---------------- Aktionen (14)
      B("legkora_sendMessage", COLOR_ACTION, "send message %1", [valueIn("MESSAGE", "Value", lit("Hello!"))]),
      B("legkora_giveItem", COLOR_ACTION, "give item %1 x %2", [text("ITEM"), number("COUNT", 1)]),
      B("legkora_removeItem", COLOR_ACTION, "remove item %1 x %2", [text("ITEM"), number("COUNT", 1)]),
      B("legkora_placeBlock", COLOR_ACTION, "place block %1", [text("BLOCK")]),
      B("legkora_breakBlock", COLOR_ACTION, "break block %1", [text("BLOCK")]),
      B("legkora_teleport", COLOR_ACTION, "teleport to %1 %2 %3",
        [valueIn("X", "Value", lit(0)), valueIn("Y", "Value", lit(64)), valueIn("Z", "Value", lit(0))]),
      B("legkora_playSound", COLOR_ACTION, "play sound %1 custom %2 vol %3 pitch %4",
        soundArgs()),
      B("legkora_giveEffect", COLOR_ACTION, "give effect %1 %2s %3",
        [text("EFFECT"), number("DURATION", 10), number("AMPLIFIER", 0)]),
      B("legkora_strikeLightning", COLOR_ACTION, "strike lightning at %1",
        [valueIn("TARGET", "Value", callTarget())]),
      B("legkora_spawnFirework", COLOR_ACTION, "spawn firework"),
      B("legkora_setHealth", COLOR_ACTION, "set health %1", [valueIn("HEALTH", "Value", lit(20))]),
      B("legkora_damage", COLOR_ACTION, "damage %1", [valueIn("AMOUNT", "Value", lit(1))]),
      B("legkora_openInventory", COLOR_ACTION, "open inventory %1", [text("INVENTORY")]),
      B("legkora_log", COLOR_ACTION, "log %1", [valueIn("MESSAGE", "Value", lit("info"))]),

      // ---------------- Kontrollen (6)
      B("legkora_if", COLOR_CONTROL, "if %1 do %2 else %3",
        [valueIn("COND", ["Boolean", "Value"], cmpTrue()), { type: "input_statement", name: "THEN" },
         { type: "input_statement", name: "ELSE" }]),
      B("legkora_repeat", COLOR_CONTROL, "repeat %1 times %2",
        [valueIn("TIMES", "Value", lit(10)), { type: "input_statement", name: "BODY" }]),
      B("legkora_while", COLOR_CONTROL, "while %1 %2",
        [valueIn("COND", ["Boolean", "Value"], cmpTrue()), { type: "input_statement", name: "BODY" }]),
      B("legkora_setVariable", COLOR_CONTROL, "set variable %1 = %2",
        [text("NAME"), valueIn("VALUE", "Value", lit(0))]),
      B("legkora_wait", COLOR_CONTROL, "wait %1 ticks", [valueIn("TICKS", "Value", lit(20))]),
      B("legkora_stop", COLOR_CONTROL, "stop", [], { next: false }),

      // ---------------- Werte (11)
      B("legkora_literal", COLOR_VALUE, "%1", [text("VALUE")],
        { output: "Value", previous: null, next: null }),
      B("legkora_variable", COLOR_VALUE, "variable %1", [text("NAME")],
        { output: "Value", previous: null, next: null }),
      B("legkora_config", COLOR_VALUE, "config %1", [text("NAME")],
        { output: "Value", previous: null, next: null }),
      B("legkora_playerProperty", COLOR_VALUE, "player %1", [dropdown("PROP", [
        ["name", "name"], ["health", "health"], ["food", "food"],
        ["x", "x"], ["y", "y"], ["z", "z"],
        ["xp", "xp"], ["gamemode", "gamemode"],
      ])], { output: "Value", previous: null, next: null }),
      B("legkora_worldProperty", COLOR_VALUE, "world %1", [dropdown("PROP", [
        ["time", "time"], ["day", "day"], ["weather", "weather"],
        ["playerCount", "playerCount"],
      ])], { output: "Value", previous: null, next: null }),
      B("legkora_random", COLOR_VALUE, "random %1 .. %2",
        [valueIn("MIN", "Value", lit(0)), valueIn("MAX", "Value", lit(10))],
        { output: "Value", previous: null, next: null }),
      B("legkora_math", COLOR_VALUE, "%1 %2 %3",
        [valueIn("LEFT", "Value", lit(0)), dropdown("OP", [["+", "add"], ["-", "sub"], ["*", "mul"], ["/", "div"]]),
         valueIn("RIGHT", "Value", lit(0))],
        { output: "Value", previous: null, next: null }),
      B("legkora_compare", COLOR_VALUE, "%1 %2 %3",
        [valueIn("LEFT", "Value", lit(0)), dropdown("OP", [["=", "eq"], ["≠", "neq"], [">", "gt"], ["<", "lt"], ["≥", "gte"], ["≤", "lte"]]),
         valueIn("RIGHT", "Value", lit(0))],
        { output: "Boolean", previous: null, next: null }),
      B("legkora_logic", COLOR_LOGIC, "%1 %2 %3",
        [valueIn("LEFT", ["Boolean", "Value"], cmpTrue()),
         dropdown("OP", [["and", "and"], ["or", "or"]]),
         valueIn("RIGHT", ["Boolean", "Value"], cmpTrue())],
        { output: "Boolean", previous: null, next: null }),
      B("legkora_not", COLOR_LOGIC, "not %1", [valueIn("VALUE", ["Boolean", "Value"], cmpTrue())],
        { output: "Boolean", previous: null, next: null }),
      B("legkora_call", COLOR_VALUE, "call %1", [text("FUNCTION")],
        { output: "Value", previous: null, next: null }),
    ];
  },

  toolbox() {
    const cat = (name, colour, types) => ({
      kind: "category", name, colour, contents:
        types.map(t => ({ kind: "block", type: t })),
    });
    return { kind: "categoryToolbox", contents: [
      cat(I18n.t("cat.trigger"), COLOR_TRIGGER, ["legkora_trigger", "legkora_sound_trigger"]),
      cat(I18n.t("cat.actions"), COLOR_ACTION, [
        "legkora_sendMessage", "legkora_giveItem", "legkora_removeItem",
        "legkora_placeBlock", "legkora_breakBlock", "legkora_teleport",
        "legkora_playSound", "legkora_giveEffect", "legkora_strikeLightning",
        "legkora_spawnFirework", "legkora_setHealth", "legkora_damage",
        "legkora_openInventory", "legkora_log",
      ]),
      cat(I18n.t("cat.controls"), COLOR_CONTROL, [
        "legkora_if", "legkora_repeat", "legkora_while",
        "legkora_setVariable", "legkora_wait", "legkora_stop",
      ]),
      cat(I18n.t("cat.values"), COLOR_VALUE, [
        "legkora_literal", "legkora_variable", "legkora_config",
        "legkora_playerProperty", "legkora_worldProperty", "legkora_random",
        "legkora_math", "legkora_compare", "legkora_logic", "legkora_not",
        "legkora_call",
      ]),
    ] };
  },
};
