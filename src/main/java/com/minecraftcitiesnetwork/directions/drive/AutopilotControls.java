package com.minecraftcitiesnetwork.directions.drive;

/**
 * What an autopilot does with the pedals and the wheel for one tick, each from -1 to 1.
 *
 * @param throttle above 0 accelerates, below 0 brakes, and 0 coasts
 * @param steer    above 0 turns right
 */
public record AutopilotControls(double throttle, double steer) {
}
