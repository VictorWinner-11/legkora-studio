package de.legkora.loader;

import de.legkora.loader.ui.LegkoraOverviewScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Client-Entrypoint: fügt den Legkora-Button ins Haupt- und Pausemenü ein.
 *
 * <p>Design wie Mod Menu: 20×20-Icon-Button mit Label „L" und Tooltip „Legkora",
 * nur einmal pro Screen. Platzierung:
 * <ol>
 *   <li>Gibt es bereits kleine quadratische Icon-Buttons (Sprache, Barrierefreiheit,
 *       Mod Menu …), reiht sich der Button in diese Reihe ein (rechts außen) und die
 *       gesamte Reihe wird gemeinsam zentriert.</li>
 *   <li>Gibt es keine Icon-Reihe, wird der Button rechts neben den untersten normalen
 *       Menü-Button gesetzt – garantiert ohne Überlappung.</li>
 * </ol>
 *
 * <p>MC 26.4: {@code addRenderableWidget} ist protected → Buttons über Fabric
 * {@link Screens#getWidgets(net.minecraft.client.gui.screens.Screen)} einfügen;
 * Screens öffnen mit {@code setScreenAndShow}.</p>
 */
public class LegkoraClient implements ClientModInitializer {

    private static final int BUTTON_SIZE = 20;
    private static final int GAP = 4;

    @Override
    public void onInitializeClient() {
        // Dynamisches Ressourcenpaket (Texturen der Items/Blöcke) anhängen.
        // Läuft während des Minecraft-Konstruktors vor dem ersten Resource-Reload –
        // wenn das Repository noch nicht existiert, wird es beim Client-Start nachgezogen.
        try {
            var mc = net.minecraft.client.Minecraft.getInstance();
            if (mc != null && mc.getResourcePackRepository() != null) {
                de.legkora.loader.registry.LegkoraDynamicResources.attachTo(mc.getResourcePackRepository());
            }
        } catch (Throwable t) {
            Legkora.LOGGER.warn("[Legkora] Pack-Repository noch nicht verfügbar – hänge beim Client-Start an", t);
        }
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STARTED.register(client -> {
            if (!de.legkora.loader.registry.LegkoraDynamicResources.attachTo(client.getResourcePackRepository())) {
                return;
            }
            // Nachträglich angehängt → Reload, damit die Texturen geladen werden.
            try {
                client.reloadResourcePacks();
            } catch (Throwable ignored) {
            }
        });

        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof TitleScreen) && !(screen instanceof PauseScreen)) {
                return;
            }
            List<AbstractWidget> widgets = Screens.getWidgets(screen);

            // Nur einmal pro Screen (z. B. bei rebuildWidgets)
            boolean alreadyThere = widgets.stream()
                    .anyMatch(w -> "L".equals(w.getMessage().getString()));
            if (alreadyThere) {
                return;
            }

            // 1) Vorhandene Icon-Reihe (20×20, tolerant bis 24×24) suchen
            List<AbstractWidget> row = widgets.stream()
                    .filter(LegkoraClient::isSmallSquare)
                    .toList();

            int x;
            int y;
            if (!row.isEmpty()) {
                int rowY = row.stream().mapToInt(AbstractWidget::getY).max().orElse(0);
                int maxRight = row.stream().mapToInt(w -> w.getX() + w.getWidth()).max().orElse(0);
                x = maxRight + GAP;
                y = rowY;
            } else {
                // 2) Fallback: rechts neben den untersten normalen Menü-Button
                AbstractWidget anchor = widgets.stream()
                        .filter(w -> w != null && w.getWidth() > 0)
                        .max(Comparator.comparingInt(AbstractWidget::getY)
                                .thenComparingInt(AbstractWidget::getX))
                        .orElse(null);
                if (anchor != null) {
                    x = anchor.getX() + anchor.getWidth() + GAP;
                    y = anchor.getY();
                } else {
                    // 3) Leerer Screen: mittig unter dem Logo-Bereich
                    x = width / 2 - BUTTON_SIZE / 2;
                    y = height / 4 + 148;
                }
            }

            Button button = Button.builder(Component.literal("L"), btn ->
                            client.setScreenAndShow(new LegkoraOverviewScreen(screen)))
                    .tooltip(Component.translatable("legkora.button"))
                    .bounds(x, y, BUTTON_SIZE, BUTTON_SIZE)
                    .build();
            widgets.add(button);

            // Icon-Reihe (inkl. unserem Button) gemeinsam zentrieren
            if (!row.isEmpty()) {
                centerRow(widgets, width);
            }
        });
    }

    private static boolean isSmallSquare(AbstractWidget w) {
        return w.getWidth() == BUTTON_SIZE && w.getHeight() == BUTTON_SIZE;
    }

    /** Zentriert alle kleinen quadratischen Widgets der untersten Reihe gemeinsam. */
    private static void centerRow(List<AbstractWidget> widgets, int screenWidth) {
        List<AbstractWidget> squares = widgets.stream()
                .filter(LegkoraClient::isSmallSquare)
                .toList();
        if (squares.isEmpty()) {
            return;
        }
        int maxY = squares.stream().mapToInt(AbstractWidget::getY).max().orElse(0);
        List<AbstractWidget> bottomRow = new ArrayList<>(squares.stream()
                .filter(w -> w.getY() == maxY)
                .sorted(Comparator.comparingInt(AbstractWidget::getX))
                .toList());

        int totalWidth = bottomRow.size() * BUTTON_SIZE + (bottomRow.size() - 1) * GAP;
        int startX = (screenWidth - totalWidth) / 2;
        for (int i = 0; i < bottomRow.size(); i++) {
            bottomRow.get(i).setX(startX + i * (BUTTON_SIZE + GAP));
        }
    }
}
