package de.legkora.loader.ui;

import de.legkora.loader.Legkora;
import de.legkora.loader.LegkoraMod;
import de.legkora.loader.util.LegkoraPaths;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;

/**
 * Detailansicht eines Mods: Metadaten (Name, Autor, Beschreibung, Icon) und
 * Buttons „Aktivieren/Deaktivieren", „Konfigurieren" (nur wenn config nicht leer)
 * und „Löschen" (verschiebt die Datei nach {@code legkora/trash/}).
 *
 * <p>MC 26.4: Zeichnen über {@link #extractRenderState(GuiGraphicsExtractor)};
 * Icon als farbiger Buchstaben-Avatar.</p>
 */
public class LegkoraModDetailScreen extends Screen {

    private final Screen parent;
    private final String modId;

    /** Y-Position des ersten Buttons; Status liegt 24 px darüber. */
    private static final int BUTTON_START_Y = 156;
    private static final int BUTTON_SPACING = 24;

    public LegkoraModDetailScreen(Screen parent, String modId) {
        super(Component.translatable("legkora.overview.title"));
        this.parent = parent;
        this.modId = modId;
    }

    private de.legkora.loader.model.LegkoraModEntry entry() {
        return LegkoraMod.registry() == null ? null : LegkoraMod.registry().get(modId);
    }

    @Override
    protected void init() {
        var entry = entry();
        var registry = LegkoraMod.registry();
        if (entry == null || registry == null) {
            addRenderableWidget(Button.builder(Component.translatable("legkora.detail.back"), b -> onClose())
                    .bounds(this.width / 2 - 100, this.height - 28, 200, 20).build());
            return;
        }

        boolean enabled = registry.isEnabled(modId);
        int y = BUTTON_START_Y;

        // Aktivieren / Deaktivieren
        addRenderableWidget(Button.builder(
                        Component.translatable(enabled ? "legkora.detail.disable" : "legkora.detail.enable"),
                        b -> {
                            registry.setEnabled(modId, !registry.isEnabled(modId));
                            this.rebuildWidgets();
                        })
                .bounds(this.width / 2 - 100, y, 200, 20).build());
        y += BUTTON_SPACING;

        // Konfigurieren (nur wenn config nicht leer)
        if (!entry.configFields().isEmpty()) {
            addRenderableWidget(Button.builder(Component.translatable("legkora.detail.configure"), b ->
                            this.minecraft.setScreenAndShow(ClothConfigTranslator.build(this, entry)))
                    .bounds(this.width / 2 - 100, y, 200, 20).build());
            y += BUTTON_SPACING;
        }

        // Löschen → Papierkorb
        addRenderableWidget(Button.builder(Component.translatable("legkora.detail.delete"), b -> deleteMod())
                .bounds(this.width / 2 - 100, y, 200, 20).build());

        addRenderableWidget(Button.builder(Component.translatable("legkora.detail.back"), b -> onClose())
                .bounds(this.width / 2 - 100, this.height - 28, 200, 20).build());
    }

    /** Farben (ARGB): Weiß ohne Alpha-Byte ist in der neuen GUI unsichtbar! */
    private static final int COL_TEXT = 0xFFFFFFFF;
    private static final int COL_TEXT_DIM = 0xFF999999;
    private static final int COL_TEXT_SOFT = 0xFFCCCCCC;
    private static final int COL_ACCENT = 0xFF7C3AED;

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        super.extractRenderState(g);
        g.centeredText(this.font, this.title, this.width / 2, 12, COL_TEXT);

        var entry = entry();
        if (entry == null) {
            g.centeredText(this.font, Component.translatable("legkora.detail.error"),
                    this.width / 2, 60, 0xFFCC6666);
            return;
        }

        // Kopf-Panel
        int panelTop = 30;
        int panelBottom = 112;
        g.fill(20, panelTop, this.width - 20, panelBottom, 0xB0121218);
        g.fill(20, panelTop, this.width - 20, panelTop + 1, 0xFF3A3A50);
        g.fill(20, panelBottom - 1, this.width - 20, panelBottom, 0xFF3A3A50);
        g.fill(20, panelTop, 21, panelBottom, 0xFF3A3A50);
        g.fill(this.width - 21, panelTop, this.width - 20, panelBottom, 0xFF3A3A50);

        // Icon als farbiger Buchstaben-Avatar
        int iconX = this.width / 2 - 16;
        g.fill(iconX, 38, iconX + 32, 70, COL_ACCENT);
        String letter = entry.name() == null || entry.name().isEmpty()
                ? "?" : entry.name().substring(0, 1).toUpperCase();
        g.centeredText(this.font, letter, iconX + 16, 48, COL_TEXT);

        g.centeredText(this.font, entry.name(), this.width / 2, 78, COL_TEXT);
        String author = entry.author() == null || entry.author().isEmpty()
                ? Component.translatable("legkora.detail.no_author").getString() : entry.author();
        g.centeredText(this.font, Component.translatable("legkora.overview.by").getString()
                + " " + author, this.width / 2, 90, COL_TEXT_DIM);

        String description = entry.description() == null || entry.description().isEmpty()
                ? Component.translatable("legkora.detail.no_description").getString() : entry.description();
        g.centeredText(this.font, wrap(description, 60), this.width / 2, 118, COL_TEXT_SOFT);

        boolean enabled = LegkoraMod.registry().isEnabled(modId);
        String status = enabled ? Component.translatable("legkora.overview.enabled").getString()
                : Component.translatable("legkora.overview.disabled").getString();
        // Status mindestens 24 px oberhalb des ersten Buttons (kein Überlappen)
        int statusY = BUTTON_START_Y - 24;
        g.centeredText(this.font, status, this.width / 2, statusY, enabled ? 0xFF77DD77 : 0xFFCC6666);
    }

    private void deleteMod() {
        var entry = entry();
        if (entry == null) {
            onClose();
            return;
        }
        try {
            Path trash = LegkoraPaths.trashDir();
            Path source = entry.legkoraFile();
            Path target = trash.resolve(Instant.now().toEpochMilli() + "_" + source.getFileName());
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
            Legkora.LOGGER.info("[Legkora:{}] Datei in Papierkorb verschoben: {}", modId, target);
        } catch (Exception e) {
            Legkora.LOGGER.warn("[Legkora:{}] Mod-Datei konnte nicht gelöscht werden", modId, e);
        }
        LegkoraMod.registry().reload();
        onClose();
    }

    @Override
    public void onClose() {
        this.minecraft.setScreenAndShow(parent);
    }

    private static String wrap(String text, int maxLineLength) {
        if (text == null || text.length() <= maxLineLength) {
            return text == null ? "" : text;
        }
        StringBuilder sb = new StringBuilder();
        for (String word : text.split(" ")) {
            if (sb.length() > 0 && sb.length() + word.length() + 1 > maxLineLength) {
                sb.append('\n');
            } else if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(word);
        }
        return sb.toString();
    }
}
