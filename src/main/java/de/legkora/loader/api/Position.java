package de.legkora.loader.api;

import net.minecraft.core.BlockPos;

/**
 * 3D-Position (double-Genauigkeit), unabhängig von Minecraft-Klassen im Interpreter.
 */
public record Position(double x, double y, double z) {

    public BlockPos blockPos() {
        return new BlockPos((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
    }

    @Override
    public String toString() {
        return "(" + x + ", " + y + ", " + z + ")";
    }
}
