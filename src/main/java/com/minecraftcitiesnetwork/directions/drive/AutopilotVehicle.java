package com.minecraftcitiesnetwork.directions.drive;

/**
 * What an autopilot needs to know of the vehicle it drives. Speeds are in blocks a tick.
 *
 * @param speed    the fastest to drive it
 * @param turnRate the degrees a tick it turns at full lock
 * @param braking  the speed it loses each tick it brakes
 * @param ahead    how far its nose is ahead of its position
 */
public record AutopilotVehicle(double speed, double turnRate, double braking, double ahead, double halfWidth) {
}
