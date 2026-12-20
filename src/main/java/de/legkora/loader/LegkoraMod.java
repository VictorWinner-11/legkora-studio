package de.legkora.loader;

import de.legkora.loader.api.GameAPIRegistry;
import de.legkora.loader.interpreter.EventDispatcher;
import de.legkora.loader.interpreter.Scheduler;
import de.legkora.loader.registry.LegkoraItemBlockRegistrar;
import de.legkora.loader.registry.LegkoraJukeboxRegistrar;
import de.legkora.loader.registry.LegkoraModRegistry;
import de.legkora.loader.registry.LegkoraRecipeRegistrar;
import de.legkora.loader.registry.LegkoraSoundRegistrar;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

/**
 * Main-Entrypoint von Legkora:
 * <ol>
 *   <li>legt den {@code legkora/}-Ordner fest und lädt alle .legkora-Dateien,</li>
 *   <li>registriert den Item-/Block-Pool <b>vor</b> dem Registry-Freeze,</li>
 *   <li>erkennt die GameAPI,</li>
 *   <li>registriert Fabric-Ereignis-Hooks, Scheduler-Tick, Variablen-Persistenz.</li>
 * </ol>
 */
public class LegkoraMod implements ModInitializer {
    public static final String MOD_ID = "legkora";
    public static final Logger LOGGER = LoggerFactory.getLogger("Legkora");
    private static LegkoraModRegistry REGISTRY;
    private static MinecraftServer SERVER;

    @Override
    public void onInitialize() {
        Path legkoraDir = FabricLoader.getInstance().getGameDir().resolve("legkora");
        REGISTRY = new LegkoraModRegistry(legkoraDir);
        REGISTRY.reload();
        LegkoraSoundRegistrar.registerPool(REGISTRY);
        LegkoraItemBlockRegistrar.registerPool(REGISTRY);
        GameAPIRegistry.detect();

        EventDispatcher.registerFabricHooks();

        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            SERVER = server;
            REGISTRY.variables().loadAll(legkoraDir.resolve("variables"));
            LegkoraRecipeRegistrar.registerRecipes(server, REGISTRY);
            // Musik-Disk-Songs vor dem ersten Login in die Welt-Registry hängen
            LegkoraJukeboxRegistrar.registerSongs(server);
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            REGISTRY.variables().saveAll(legkoraDir.resolve("variables"));
        });
        ServerTickEvents.END_SERVER_TICK.register(s -> Scheduler.tick());

        LOGGER.info("[Legkora] Loader initialisiert (legkora/ = {})", legkoraDir);
    }

    public static LegkoraModRegistry registry() {
        return REGISTRY;
    }

    public static MinecraftServer getServer() {
        return SERVER;
    }
}
