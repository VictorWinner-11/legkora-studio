package de.legkora.loader.ui;

import de.legkora.loader.model.ConfigField;
import de.legkora.loader.model.LegkoraModEntry;
import me.shedaniel.clothconfig2.api.AbstractConfigListEntry;
import me.shedaniel.clothconfig2.api.ConfigBuilder;
import me.shedaniel.clothconfig2.api.ConfigCategory;
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Übersetzt die {@link ConfigField}-Deklaration einer .legkora-Datei in ein
 * ClothConfig-Screen. {@code setSaveConsumer} schreibt in die {@code values}-Map,
 * {@code setSavingRunnable} persistiert über {@code entry.saveConfigValues(values)}.
 *
 * <p>ClothConfig 26.4.173: Der gemeinsame Entry-Typ ist {@link AbstractConfigListEntry}
 * (früher {@code ConfigEntry}); {@code startDoubleSlider} wurde durch
 * {@code startDoubleField} + {@code setMin}/{@code setMax} ersetzt; Choices laufen
 * über {@code startStringDropdownMenu} + {@code setSelections}; {@code setMaxLength}
 * existiert nicht mehr – String-Längen werden beim Speichern geklemmt.</p>
 */
public final class ClothConfigTranslator {

    private ClothConfigTranslator() {
    }

    public static Screen build(Screen parent, LegkoraModEntry entry) {
        ConfigBuilder builder = ConfigBuilder.create()
                .setParentScreen(parent)
                .setTitle(Component.literal(entry.name() + " – Einstellungen"));
        ConfigCategory category = builder.getOrCreateCategory(Component.literal(entry.name()));
        ConfigEntryBuilder eb = builder.entryBuilder();
        Map<String, Object> values = new HashMap<>(entry.loadConfigValues());

        for (ConfigField field : entry.configFields()) {
            Object current = values.containsKey(field.key()) ? values.get(field.key()) : defaultFor(field);
            AbstractConfigListEntry<?> ce = switch (field) {
                case ConfigField.NumberField f -> buildNumber(eb, f, current, values);
                case ConfigField.BooleanField f -> buildBoolean(eb, f, current, values);
                case ConfigField.ChoiceField f -> buildChoice(eb, f, current, values);
                case ConfigField.StringField f -> buildString(eb, f, current, values);
            };
            if (ce != null) {
                category.addEntry(ce);
            }
        }

        builder.setSavingRunnable(() -> entry.saveConfigValues(values));
        return builder.build();
    }

    // ---------- Builder ----------

    private static AbstractConfigListEntry<?> buildNumber(
            ConfigEntryBuilder eb, ConfigField.NumberField f, Object current, Map<String, Object> values) {

        double value = current instanceof Number n ? n.doubleValue() : f.defaultValue();

        if (f.hasRange()) {
            // Ganzzahliger Bereich → Int-Slider, sonst Double-Feld mit Grenzen
            boolean integral = f.step() == Math.floor(f.step()) && f.step() >= 1
                    && f.min() == Math.floor(f.min()) && f.max() == Math.floor(f.max())
                    && value == Math.floor(value);
            if (integral) {
                return eb.startIntSlider(Component.literal(f.label()), (int) Math.round(value),
                                (int) f.min(), (int) f.max())
                        .setTooltip(fieldTooltip(f.tooltip()))
                        .setDefaultValue((int) f.defaultValue())
                        .setSaveConsumer(v -> values.put(f.key(), (double) v))
                        .build();
            }
            double clamped = Math.max(f.min(), Math.min(f.max(), value));
            return eb.startDoubleField(Component.literal(f.label()), clamped)
                    .setMin(f.min())
                    .setMax(f.max())
                    .setTooltip(fieldTooltip(f.tooltip()))
                    .setDefaultValue(f.defaultValue())
                    .setSaveConsumer(v -> values.put(f.key(), v))
                    .build();
        }

        // Kein Bereich deklariert → Textfeld mit Zahlenfilter
        return eb.startStrField(Component.literal(f.label()), de.legkora.loader.interpreter.ValueEvaluator.str(value))
                .setTooltip(fieldTooltip(f.tooltip()))
                .setDefaultValue(de.legkora.loader.interpreter.ValueEvaluator.str(f.defaultValue()))
                .setSaveConsumer(s -> {
                    try {
                        values.put(f.key(), Double.parseDouble(s.trim().replace(',', '.')));
                    } catch (NumberFormatException ignored) {
                        // Ungültige Eingabe → alter Wert bleibt erhalten
                    }
                })
                .build();
    }

    private static AbstractConfigListEntry<?> buildBoolean(
            ConfigEntryBuilder eb, ConfigField.BooleanField f, Object current, Map<String, Object> values) {

        boolean value = current instanceof Boolean b ? b : f.defaultValue();
        return eb.startBooleanToggle(Component.literal(f.label()), value)
                .setTooltip(fieldTooltip(f.tooltip()))
                .setDefaultValue(f.defaultValue())
                .setSaveConsumer(v -> values.put(f.key(), v))
                .build();
    }

    private static AbstractConfigListEntry<?> buildChoice(
            ConfigEntryBuilder eb, ConfigField.ChoiceField f, Object current, Map<String, Object> values) {

        String value = current instanceof String s ? s : f.defaultValue();
        var options = f.options();
        var valueList = options.stream().map(ConfigField.ChoiceField.Option::value).collect(Collectors.toList());
        Map<String, String> labelByValue = options.stream()
                .collect(Collectors.toMap(ConfigField.ChoiceField.Option::value,
                        ConfigField.ChoiceField.Option::label, (a, b) -> a));

        if (valueList.isEmpty()) {
            return null;
        }
        String initial = value != null && valueList.contains(value) ? value : valueList.get(0);

        return eb.startStringDropdownMenu(Component.literal(f.label()), initial,
                        v -> Component.literal(labelByValue.getOrDefault(v, v)))
                .setSelections(valueList)
                .setTooltip(fieldTooltip(f.tooltip()))
                .setDefaultValue(f.defaultValue())
                .setSaveConsumer(v -> values.put(f.key(), v))
                .build();
    }

    private static AbstractConfigListEntry<?> buildString(
            ConfigEntryBuilder eb, ConfigField.StringField f, Object current, Map<String, Object> values) {

        String value = current instanceof String s ? s : f.defaultValue();
        // setMaxLength existiert in ClothConfig 26.4.173 nicht → beim Speichern klemmen
        return eb.startStrField(Component.literal(f.label()), value == null ? "" : value)
                .setTooltip(fieldTooltip(f.tooltip()))
                .setDefaultValue(f.defaultValue() == null ? "" : f.defaultValue())
                .setSaveConsumer(s -> {
                    if (f.maxLength() > 0 && s.length() > f.maxLength()) {
                        s = s.substring(0, f.maxLength());
                    }
                    values.put(f.key(), s);
                })
                .build();
    }

    // ---------- Helfer ----------

    private static Component[] fieldTooltip(String tooltip) {
        return tooltip == null || tooltip.isEmpty()
                ? new Component[0]
                : new Component[]{Component.literal(tooltip)};
    }

    private static Object defaultFor(ConfigField f) {
        if (f instanceof ConfigField.NumberField n) return n.defaultValue();
        if (f instanceof ConfigField.BooleanField b) return b.defaultValue();
        if (f instanceof ConfigField.ChoiceField c) return c.defaultValue();
        if (f instanceof ConfigField.StringField s) return s.defaultValue();
        return null;
    }
}
