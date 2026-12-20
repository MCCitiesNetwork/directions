package com.minecraftcitiesnetwork.directions.model;

import org.jetbrains.annotations.NotNull;
import java.util.Set;

public record Stop(@NotNull String regionId, @NotNull String worldName, double x, double z,
        @NotNull Set<String> lines) {
    public double distance2D(@NotNull Stop other) {
        double dx = x - other.x;
        double dz = z - other.z;
        return Math.sqrt(dx * dx + dz * dz);
    }
}
