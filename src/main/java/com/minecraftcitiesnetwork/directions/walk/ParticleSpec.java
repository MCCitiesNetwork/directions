package com.minecraftcitiesnetwork.directions.walk;

import org.jetbrains.annotations.NotNull;

/** A particle as configured: a Bukkit particle name, a {@code #RRGGBB} colour for dust, and a dust size. */
public record ParticleSpec(@NotNull String type, @NotNull String color, double size) {
}
