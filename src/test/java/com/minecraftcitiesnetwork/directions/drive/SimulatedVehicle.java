package com.minecraftcitiesnetwork.directions.drive;

/** A ground vehicle as the Vehicles plugin moves one: its pedals, its eased steering and its slowing in corners. */
final class SimulatedVehicle {
    private static final double TURN_RATE = 8;
    private static final int RAMP_TICKS = 15;
    private static final double NUDGE = 0.15;

    final double maxSpeed;
    final double acceleration;
    final double ahead;
    Point at;
    /** Degrees, 0 south and 90 west. */
    double yaw;
    double speed;
    boolean wall;
    /** Walled in so closely that it cannot turn either. */
    boolean boxedIn;
    private double rate;

    SimulatedVehicle(double maxSpeed, double acceleration, double ahead) {
        this.maxSpeed = maxSpeed;
        this.acceleration = acceleration;
        this.ahead = ahead;
    }

    void put(Point at, Point facing) {
        this.at = at;
        this.yaw = Math.toDegrees(Math.atan2(-facing.x(), facing.z()));
        this.speed = 0;
    }

    /** Goes on from the midst of a drive, turning at that many degrees a tick. */
    void resume(Point at, double yaw, double speed, double rate) {
        this.at = at;
        this.yaw = yaw;
        this.speed = speed;
        this.rate = rate;
    }

    Point facing() {
        return new Point(-Math.sin(Math.toRadians(yaw)), 0, Math.cos(Math.toRadians(yaw)));
    }

    AutopilotVehicle figures(double share) {
        return new AutopilotVehicle(maxSpeed * share, TURN_RATE, acceleration * 3.5, ahead, ahead, 1.12);
    }

    void tick(AutopilotControls controls) {
        if (controls.throttle() > 0) {
            speed = speed >= maxSpeed ? speed : Math.min(maxSpeed, speed + acceleration);
        } else if (controls.throttle() == 0) {
            speed = speed > 0 ? Math.max(0, speed - acceleration) : Math.min(0, speed + acceleration);
        } else {
            speed = speed > 0 ? Math.max(0, speed - acceleration * 3.5) : speed - acceleration / 2;
        }
        if (Math.abs(rate) >= 0.9 * TURN_RATE && speed > 0.6 * maxSpeed) {
            speed = Math.max(0.6 * maxSpeed, speed * 0.985);
        }
        if (wall || boxedIn) {
            speed = 0;
        }
        Point facing = facing();
        at = new Point(at.x() + facing.x() * speed, at.y(), at.z() + facing.z() * speed);
        turn(controls.steer());
        yaw += rate;
    }

    private void turn(double steer) {
        double side = Math.signum(steer);
        if (side == 0 || boxedIn) {
            rate = 0;
            return;
        }
        double most = TURN_RATE * Math.min(1, Math.abs(steer));
        double tap = TURN_RATE * NUDGE;
        rate = Math.signum(rate) != side ? side * Math.min(tap, most)
                : side * Math.min(most, Math.abs(rate) + (TURN_RATE - tap) / (RAMP_TICKS - 1));
    }
}
