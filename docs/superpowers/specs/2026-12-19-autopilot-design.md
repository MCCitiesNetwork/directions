# Autopilot

**Status:** approved, 2026-12-19. Builds on `2026-12-19-driving-directions-design.md`.

## 1. Goal

A driver following `/gps` or `/compass` can let the vehicle drive itself along the road route. A server
chooses which vehicles can do this, or switches it on for all of them.

**Success criteria**

- In a vehicle that allows it, `/gps auto` follows the route to its end in the right-hand lane and stops.
- Pressing W, A, S or D gives the driver control in that same tick.
- It does not drive into a vehicle or player standing in its lane that it could have stopped for.
- With nothing configured, no vehicle has autopilot.

**Non-goals.** Driving with nobody at the wheel, parking, overtaking, reversing, turning round, traffic
lights, giving way at junctions, and anything but land vehicles.

## 2. Settings

These live in the Vehicles plugin, because they describe vehicles.

For all vehicles, in `general.yml`:

```yaml
autopilot:
  # Master switch. true gives every land vehicle autopilot, whatever its own file says.
  all-vehicles: false
  # The share of its top speed a vehicle drives itself at. 0.1-1.
  speed: 0.7
```

For one vehicle, in its own file. Like other settings there, a variant can override its kind:

```yaml
autopilot:
  enabled: true
  speed: 0.6    # optional; the general.yml value when left out
```

| `all-vehicles` | Vehicle's `enabled` | Autopilot |
|---|---|---|
| true | anything | yes |
| false | true | yes |
| false | false or left out | no |

The master switch wins even over `enabled: false`, because it is meant to turn autopilot on for all
vehicles. A kind that does not travel on land never has autopilot; `enabled: true` on one logs a warning.

A player also needs `gps.autopilot`, a Directions permission that everyone has by default.

## 3. What the driver sees

A route message in chat ends in an **[Autopilot]** button when the driver's vehicle allows it, so that nobody has to know
a command. The button runs `/gps auto on`, which never turns autopilot off, however old the message is. `/gps auto` turns
it on, and off again, for those who cannot click: Bedrock players, and servers with `driving.chat: false`. Both work for
a `/compass` destination too. `auto` therefore cannot be typed as a destination, as `stop` already cannot.

It starts once all of these hold. Until then it waits, and chat says once what for:

- There is a road route, the vehicle is on it, and it faces within 60 degrees of the way the route goes.
  Autopilot cannot turn round.
- The driver holds no movement key. Otherwise it would end as it started, since they are driving to the route.

It refuses at once, and says why, if the player is not at the wheel, has no permission or no destination, if the vehicle
or the Vehicles version has no autopilot, or if the route has already ended. Getting out stops the waiting.

It gives control back, and chat says why, when:

| Event | Vehicle |
|---|---|
| The driver presses W, A, S or D | Does what the key says |
| The route ends, or needs a U-turn | Has already braked to a stop |
| The route is lost, or a new one starts behind the vehicle | Brakes to a stop |
| Something has blocked the lane for 10 seconds | Is already stopped |
| It has been trying to move for 3 seconds and has not | Is already stopped |
| `/gps auto`, `/gps stop`, or a new destination | Coasts |
| The driver gets out, or the vehicle runs out of fuel or breaks down | As without autopilot |

Except at the route's end, or with a dead engine or a fault, that message ends in a **[Resume]** button.

The space bar does not cancel it, because some vehicles use it for an ability. Turn messages in chat, the
arrow and the trail carry on as usual.

## 4. How it works

Directions decides where to go. Vehicles turns that into movement, with the same acceleration, steering,
fuel use and collisions as a driver's keys.

### 4.1 Vehicles API

`VehicleRef` gains:

- `boolean allowsAutopilot()`: the result of section 2.
- `double autopilotSpeed()`: the speed limit in blocks a tick, from the vehicle's top speed and its share.
- `double speed()`, `float yaw()`, `double turnRate()`, `double braking()`: what the steering needs.
- `VehicleSize size()`: how far it reaches ahead of, behind and either side of its location.
- `boolean engageAutopilot(Autopilot autopilot)`: false if the vehicle does not allow it or has no driver.
- `void releaseAutopilot()`.

`Autopilot` is an interface the caller implements:

- `Controls controls()` is asked once a tick. `Controls(double throttle, float steer)` has both from -1 to 1:
  a positive throttle accelerates and a negative one brakes; a positive steer turns right, as yaw does.
- `void ended(End reason)` is called once. The reasons are `DRIVER_INPUT`, `DRIVER_LEFT`, `NO_ENGINE`,
  `RELEASED` and `FAILED`.

Vehicles reads the driver's keys first. A movement key ends the autopilot and is used in that tick. If
`controls()` throws, the autopilot ends with `FAILED` and is logged once.

Directions is public and Vehicles is private, so Directions compiles against hand-written stubs of these
types, as it already does for the rest of the API.

### 4.2 Steering and speed (Directions, no Bukkit types)

`DriveAutopilot` takes the route, the position along it, and the vehicle's heading and speed. It returns the
controls.

- **Path.** The lane of the whole route, a point every block, with each point averaged with the 5 either side.
  That rounds its corners. It is worked out once for each route.
- **Steering.** Aim at the path 4 blocks plus 6 ticks of travel ahead, and past its end in a straight line. The
  steering share is the angle to that point over what the vehicle can turn in 5 ticks. Progress along the path never
  goes backwards, because in a hairpin the lane just driven is as near as the one to take.
- **Speed.** The limit is the lowest of the autopilot speed, what each bend within braking distance allows,
  and what still lets it stop for the route's end or an obstacle. A bend of radius r allows 0.4 times the
  turn rate (in radians a tick) times r. While it is still turning, the point it steers for counts as such a bend, or
  it would speed up half-way round a hairpin.
- **Braking distance** is planned with 0.8 of the brakes: `speed² / (2 × 0.8 × braking)`. For a car at 25 blocks a
  second, about 50 blocks.
- It never asks for reverse.
- **U-turns.** A route can turn round at a dead end. Autopilot cannot, so it stops 2 blocks short and says so.

### 4.3 Obstacles

Every 4 ticks, look along the lane for the braking distance. A vehicle, player or other living entity within
half the vehicle's width plus half a block of the lane, and within 3 blocks of its height, is an obstacle. The
vehicle stops 3 blocks short of it and drives on when it moves. Its own riders do not count, and
nothing behind its nose does, so neither does what it tows. The margin is half a block because two cars
passing on a 6-block street are only 3 blocks apart, centre to centre.

Blocks are not looked for. A closed gate or a wall across a road stops the vehicle by collision, and the
3-second rule then gives control back.

## 5. Errors and older versions

- An older Vehicles without these methods: `/gps auto` says this server's Vehicles version has no autopilot.
  Directions checks once at start-up. Road guidance is unaffected.
- A reload of either plugin ends every autopilot.
- If the setting is turned off while a vehicle drives itself, the reload ends it.

## 6. Performance

One vehicle on autopilot should take under 0.05 ms a tick in Directions, obstacle checks included.
`/directions debug walk` gets a line for it. Nothing runs for vehicles that are not on autopilot.

## 7. Testing

- **Vehicles unit tests:** every row of the settings table, variant over kind, a movement key ending the
  autopilot in the same tick, the space bar not ending it, and a throwing autopilot.
- **Directions unit tests:** a simulated vehicle with the Vehicles plugin's acceleration, braking and
  steering ramp drives routes across the real Reveille network, for the slowest and fastest land vehicles.
  It must keep its lane on the straights, be past the road's edge for under 0.5% of the time and never by more than
  3 blocks, never reverse, and stop within 4 blocks of the end. Obstacles ahead, crossing and beside the lane.
- **On a server, by hand:** a bend, a roundabout, a highway exit, a parked car, a hill, and cancelling by key
  on Java and Bedrock.

## 8. Known limitations

- It does not give way at junctions or obey signals. It only brakes for what is already in its lane.
- Some slip roads are not marked one-way and 17 joins in the road file are guesses. Autopilot will follow a
  wrong one until it is blocked. A driver would have noticed.
- It may reach the route's end in a lane, not a parking space, because the road file has no parking.
- A vehicle that is towing cuts corners. A server can leave autopilot off for towing vehicles.
- The lane and speed constants in 4.2 are starting values. The simulation decides the final ones.

## 9. Alternatives not chosen

- **Moving the vehicle along the route directly.** Smoother, but it would pass through other vehicles and
  ignore fuel and damage.
- **All of it in Vehicles.** Vehicles would then need the road network and route search that Directions has.
- **The settings in Directions.** Vehicle names would be repeated in a second plugin and go stale there.
