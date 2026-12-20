package com.minecraftcitiesnetwork.directions.drive;

import org.jetbrains.annotations.NotNull;

/**
 * An instruction.
 *
 * @param at    how far along the route its first junction is
 * @param until how far along the route its last junction is
 * @param exit  the exit to take, or 0 when it is not a roundabout
 */
public record Turn(double at, double until, @NotNull TurnKind kind, int exit) {
}
