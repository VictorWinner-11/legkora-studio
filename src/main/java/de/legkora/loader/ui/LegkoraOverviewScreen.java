package de.legkora.loader.ui;

import de.legkora.loader.Legkora;
import de.legkora.loader.LegkoraMod;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Übersicht der Legkora-Verwaltung im Hauptmenü – im Stil des Fabric Mod Menu:
 * Titel oben links, Reload/Ordner oben rechts, Suchfeld, Mod-Liste in einem Panel
 * (Icon-Avatar, Name weiß, „von <Autor> · Aktiv/Inaktiv" grau darunter), unten „Zurück".
 *
 * <p>MC 26.4: Screens zeichnen über {@link #extractRenderState(GuiGraphicsExtractor)};
 * Farben sind ARGB – Weiß muss als {@code 0xFFFFFFFF} (mit Alpha) gezeichnet werden,
 * sonst ist es unsichtbar. Icons ohne GPU-Texturen als farbiger Buchstaben-Avatar.</p>
 */
public class LegkoraOverviewScreen extends Screen {

    private final Screen parent;

    /** Zeile: entweder geladener Mod (id) oder fehlgeschlagene Datei (null). */
    private record Row(String id, String name, String author, boolean failed, String failReason) {
    }

    private final List<Row> allRows = new ArrayList<>();
    private final List<Row> visibleRows = new ArrayList<>();
    private double scroll;
    private static final int ROW_HEIGHT = 28;
    private static final int PANEL_X = 20;

    /** Farben (ARGB): Weiß ohne Alpha-Byte ist in der neuen GUI unsichtbar! */
    private static final int COL_TEXT = 0xFFFFFFFF;
    private static final int COL_TEXT_DIM = 0xFFAAAAAA;
    private static final int COL_TEXT_FAIL = 0xFFCC6666;
    private static final int COL_ACCENT = 0xFF7C3AED;
    private static final int COL_PANEL_BG = 0xB0121218;
    private static final int COL_PANEL_BORDER = 0xFF3A3A50;
    private static final int COL_ROW_HOVER = 0x50FFFFFF;
    private static final int COL_RESTART = 0xFFFFAA00;

    /** True, wenn nach einem Reload neue Items/Blöcke nicht registriert werden konnten. */
    private boolean restartHint;
    private EditBox searchBox;

    public LegkoraOverviewScreen(Screen parent) {
        super(Component.translatable("legkora.overview.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int bw = 100;
        addRenderableWidget(Button.builder(Component.translatable("legkora.overview.reload"), b -> {
            LegkoraMod.registry().reload();
            // Neue Item-/Block-IDs registrieren (klappt nur vor dem Registry-Freeze)
            restartHint = de.legkora.loader.registry.LegkoraItemBlockRegistrar
                    .registerNewEntries(LegkoraMod.registry());
            refreshRows();
        }).bounds(this.width - bw - 8, 8, bw, 20).build());

        addRenderableWidget(Button.builder(Component.translatable("legkora.overview.open_folder"), b ->
                openFolder()).bounds(this.width - bw - 8, 32, bw, 20).build());

        // Suchfeld (wie im Mod Menu)
        int searchWidth = Math.max(100, this.width - 2 * PANEL_X - 0);
        searchBox = new EditBox(this.font, PANEL_X, 32, searchWidth - bw - 8, 16,
                Component.translatable("legkora.overview.search"));
        searchBox.setHint(Component.translatable("legkora.overview.search"));
        searchBox.setResponder(s -> applyFilter());
        addRenderableWidget(searchBox);

        addRenderableWidget(Button.builder(Component.translatable("legkora.detail.back"), b -> onClose())
                .bounds(this.width / 2 - 100, this.height - 28, 200, 20).build());

        refreshRows();
    }

    private void refreshRows() {
        allRows.clear();
        var registry = LegkoraMod.registry();
        if (registry == null) {
            applyFilter();
            return;
        }
        for (var entry : registry.loaded()) {
            allRows.add(new Row(entry.id(), entry.name(), entry.author(), false, null));
        }
        for (var failedEntry : registry.failed().entrySet()) {
            String reason = failedEntry.getValue().isEmpty() ? "?" : failedEntry.getValue().get(0).message();
            allRows.add(new Row(null, failedEntry.getKey(), null, true, reason));
        }
        applyFilter();
    }

    private void applyFilter() {
        visibleRows.clear();
        String q = searchBox == null ? "" : searchBox.getValue().trim().toLowerCase(Locale.ROOT);
        for (Row row : allRows) {
            if (q.isEmpty()
                    || contains(row.name(), q)
                    || contains(row.author(), q)
                    || contains(row.id(), q)) {
                visibleRows.add(row);
            }
        }
        clampScroll();
    }

    private static boolean contains(String s, String q) {
        return s != null && s.toLowerCase(Locale.ROOT).contains(q);
    }

    private void clampScroll() {
        int listHeight = this.height - 36 - listTop();
        int maxScroll = Math.max(0, visibleRows.size() * ROW_HEIGHT - listHeight);
        scroll = Math.max(-maxScroll, Math.min(0, scroll));
    }

    private int listTop() {
        return 60;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        super.extractRenderState(g);
        // Titel oben links (weiß MIT Alpha – sonst unsichtbar)
        g.text(this.font, this.title, 8, 10, COL_TEXT, true);

        int listTop = listTop();
        int listBottom = this.height - 36;
        int x0 = PANEL_X;
        int w = this.width - 2 * PANEL_X;
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();

        // Panel mit Rahmen
        g.fill(x0, listTop, x0 + w, listBottom, COL_PANEL_BG);
        g.fill(x0, listTop, x0 + w, listTop + 1, COL_PANEL_BORDER);
        g.fill(x0, listBottom - 1, x0 + w, listBottom, COL_PANEL_BORDER);
        g.fill(x0, listTop, x0 + 1, listBottom, COL_PANEL_BORDER);
        g.fill(x0 + w - 1, listTop, x0 + w, listBottom, COL_PANEL_BORDER);

        if (restartHint) {
            g.centeredText(this.font, Component.translatable("legkora.overview.restart_hint"),
                    this.width / 2, listTop + 4, COL_RESTART);
        }

        if (visibleRows.isEmpty()) {
            boolean filtered = searchBox != null && !searchBox.getValue().isBlank();
            g.centeredText(this.font, Component.translatable(filtered
                            ? "legkora.overview.no_results" : "legkora.overview.empty"),
                    this.width / 2, (listTop + listBottom) / 2 - 12, COL_TEXT_DIM);
            if (!filtered) {
                g.centeredText(this.font, Component.translatable("legkora.overview.hint"),
                        this.width / 2, (listTop + listBottom) / 2 + 4, 0xFF777777);
            }
            return;
        }

        // Rows per Scissor-Clipping zeichnen
        g.enableScissor(x0, listTop, x0 + w, listBottom);
        int hoveredIndex = -1;
        for (int i = 0; i < visibleRows.size(); i++) {
            int y = listTop + 2 + (int) scroll + i * ROW_HEIGHT;
            if (y + ROW_HEIGHT < listTop || y > listBottom) {
                continue;
            }
            Row row = visibleRows.get(i);
            boolean hovered = mouseX >= x0 + 1 && mouseX < x0 + w - 1
                    && mouseY >= y && mouseY < y + ROW_HEIGHT - 2;
            if (hovered) {
                hoveredIndex = i;
                g.fill(x0 + 1, y, x0 + w - 1, y + ROW_HEIGHT - 2, COL_ROW_HOVER);
            }

            if (row.failed()) {
                g.fill(x0 + 2, y + 2, x0 + 5, y + ROW_HEIGHT - 4, 0xFFCC3333);
                g.text(this.font, "! " + row.name(), x0 + 12, y + 4, COL_TEXT_FAIL, false);
                String reason = row.failReason() == null ? "" : row.failReason();
                if (reason.length() > 60) {
                    reason = reason.substring(0, 60) + "…";
                }
                g.text(this.font, Component.translatable("legkora.overview.failed_reason")
                        .append(": ").append(reason), x0 + 12, y + 16, 0xFF886666, false);
            } else {
                var entry = LegkoraMod.registry().get(row.id());
                boolean enabled = LegkoraMod.registry().isEnabled(row.id());
                // Icon als farbiger Buchstaben-Avatar
                g.fill(x0 + 6, y + 4, x0 + 26, y + 24, COL_ACCENT);
                String letter = row.name() == null || row.name().isEmpty()
                        ? "?" : row.name().substring(0, 1).toUpperCase();
                g.centeredText(this.font, letter, x0 + 16, y + 11, COL_TEXT);
                // Name primär …
                g.text(this.font, row.name(), x0 + 34, y + 4, enabled ? COL_TEXT : 0xFF999999, false);
                // … „von <Autor> · Aktiv/Inaktiv" sekundär
                String author = row.author() == null || row.author().isEmpty()
                        ? Component.translatable("legkora.detail.no_author").getString() : row.author();
                String sub = Component.translatable("legkora.overview.by").getString() + " " + author
                        + " · " + (enabled ? Component.translatable("legkora.overview.enabled").getString()
                        : Component.translatable("legkora.overview.disabled").getString());
                g.text(this.font, sub, x0 + 34, y + 16, COL_TEXT_DIM, false);
            }
        }
        g.disableScissor();

        // Scrollbar
        int listHeight = listBottom - listTop;
        int contentHeight = visibleRows.size() * ROW_HEIGHT + 4;
        if (contentHeight > listHeight) {
            int barX = x0 + w - 3;
            g.fill(barX, listTop + 1, barX + 2, listBottom - 1, 0xFF2A2A38);
            int thumbHeight = Math.max(10, listHeight * listHeight / contentHeight);
            int maxScroll = contentHeight - listHeight;
            int progress = (int) (-scroll * (listHeight - thumbHeight) / Math.max(1, maxScroll));
            g.fill(barX, listTop + 1 + progress, barX + 2, listTop + 1 + progress + thumbHeight, 0xFF6A6A8A);
        }
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubled) {
        int listTop = listTop();
        int listBottom = this.height - 36;
        int x0 = PANEL_X;
        int w = this.width - 2 * PANEL_X;
        double mouseX = event.x();
        double mouseY = event.y();
        if (mouseX >= x0 && mouseX < x0 + w && mouseY >= listTop && mouseY < listBottom) {
            for (int i = 0; i < visibleRows.size(); i++) {
                int y = listTop + 2 + (int) scroll + i * ROW_HEIGHT;
                if (mouseY >= y && mouseY < y + ROW_HEIGHT - 2) {
                    Row row = visibleRows.get(i);
                    if (!row.failed() && LegkoraMod.registry().get(row.id()) != null) {
                        this.minecraft.setScreenAndShow(new LegkoraModDetailScreen(this, row.id()));
                    }
                    return true;
                }
            }
            return true;
        }
        return super.mouseClicked(event, doubled);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int listHeight = this.height - 36 - listTop();
        int maxScroll = Math.max(0, visibleRows.size() * ROW_HEIGHT - listHeight);
        scroll = Math.max(-maxScroll, Math.min(0, scroll + scrollY * ROW_HEIGHT));
        return true;
    }

    @Override
    public void onClose() {
        this.minecraft.setScreenAndShow(parent);
    }

    private void openFolder() {
        var dir = de.legkora.loader.util.LegkoraPaths.legkoraDir();
        try {
            java.nio.file.Files.createDirectories(dir);
            String path = dir.toAbsolutePath().toString();
            String os = System.getProperty("os.name", "").toLowerCase();
            ProcessBuilder pb;
            if (os.contains("win")) {
                // explorer.exe erwartet Windows-Pfade mit Backslashes
                pb = new ProcessBuilder("explorer", path);
            } else if (os.contains("mac") || os.contains("darwin")) {
                pb = new ProcessBuilder("open", path);
            } else {
                pb = new ProcessBuilder("xdg-open", path);
            }
            // explorer.exe liefert oft Exit-Code != 0 auch bei Erfolg – bewusst ignorieren
            pb.start();
        } catch (Exception e) {
            Legkora.LOGGER.warn("[Legkora] Ordner konnte nicht geöffnet werden: {}", dir, e);
            try {
                java.awt.Desktop.getDesktop().open(dir.toFile());
            } catch (Exception e2) {
                Legkora.LOGGER.error("[Legkora] Auch java.awt.Desktop fehlgeschlagen", e2);
            }
        }
    }
}
