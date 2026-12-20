package de.legkora.loader.model;

import java.util.List;

/**
 * Deklarierbares Konfigurationsfeld einer .legkora-Datei (Abschnitt 5.2).
 */
public sealed interface ConfigField permits
        ConfigField.NumberField, ConfigField.BooleanField,
        ConfigField.ChoiceField, ConfigField.StringField {

    String key();

    String label();

    String tooltip();

    record NumberField(String key, String label, double defaultValue,
                       double min, double max, double step, String tooltip) implements ConfigField {

        /** true, wenn eine echte Bereichsgrenze deklariert wurde. */
        public boolean hasRange() {
            return min > -Double.MAX_VALUE && max < Double.MAX_VALUE;
        }

        public double clamp(double v) {
            double lo = Math.min(min, max), hi = Math.max(min, max);
            return Math.max(lo, Math.min(hi, v));
        }
    }

    record BooleanField(String key, String label, boolean defaultValue, String tooltip) implements ConfigField {
    }

    record ChoiceField(String key, String label, String defaultValue,
                       List<Option> options, String tooltip) implements ConfigField {

        public record Option(String value, String label) {
        }
    }

    record StringField(String key, String label, String defaultValue,
                       int maxLength, String tooltip) implements ConfigField {

        public String clamp(String v) {
            if (maxLength > 0 && v != null && v.length() > maxLength) {
                return v.substring(0, maxLength);
            }
            return v == null ? "" : v;
        }
    }
}
