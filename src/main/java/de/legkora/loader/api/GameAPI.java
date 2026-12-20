package de.legkora.loader.api;

import com.google.gson.JsonObject;
import de.legkora.loader.interpreter.ExecutionContext;

/**
 * Spielabstraktion zwischen dem Interpreter und der Minecraft-Implementierung.
 * Die Fabric-Implementierung ({@code GameAPI_Fabric_26_4}) nutzt Mojang-Mappings.
 */
public interface GameAPI {

    // ---------- Spieler ----------

    double getHealth(PlayerRef p);

    void setHealth(PlayerRef p, double v);

    int getFoodLevel(PlayerRef p);

    String getGamemode(PlayerRef p);

    Position getPosition(PlayerRef p);

    void teleport(PlayerRef p, double x, double y, double z);

    void sendMessage(PlayerRef p, String text);

    void giveItem(PlayerRef p, String item, int count);

    void removeItem(PlayerRef p, String item, int count);

    void damage(PlayerRef p, double amount);

    void giveEffect(PlayerRef p, String effect, int duration, int amplifier);

    /**
     * Öffnet das Inventar des Spielers (Best-Effort, je nach Version).
     */
    void openInventory(PlayerRef p);

    PlayerRef getPlayerByName(String name);

    // ---------- Welt ----------

    void placeBlock(Position pos, String blockId);

    void breakBlock(Position pos);

    void strikeLightning(Position pos);

    void spawnFirework(Position pos);

    void playSound(Position pos, String sound, float volume, float pitch);

    long getWorldTime();

    String getWeather();

    String getDimension();

    // ---------- Funktionen (Wert-Block "call") ----------

    /**
     * Führt eine Funktion aus dem Wert-Katalog aus:
     * {@code getBlockAt, getTargetBlock, getPlayerByName, getOnlinePlayers, getItemInHand}.
     */
    Object callFunction(String name, JsonObject params, ExecutionContext ctx);
}
