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

**Non-goals.** Driving with nobody at the wheel, parking, overtaking, reversing, traffic lights, giving way at junctions, and anything but land vehicles.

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

A player also needs `directions.command.gps.auto`, a Directions permission that everyone has by default.

## 3. What the driver sees

A route message in chat ends in an **[Autopilot]** button when the driver's vehicle allows it, so that nobody has to know
a command. The button runs `/gps auto on`, which never turns autopilot off, however old the message is. `/gps auto` turns
it on, and off again, for those who cannot click: Bedrock players, and servers with `driving.chat: false`. Both work for
a `/compass` destination too. `auto` therefore cannot be typed as a destination, as `stop` already cannot.

It starts once all of these hold. Until then it waits, and chat says once what for:

- There is a road route, and the vehicle is on it. It may face the wrong way: autopilot turns round first.
- The driver holds no movement key. Otherwise it would end as it started, since they are driving to the route.

It refuses at once, and says why, if the player is not at the wheel, has no permission or no destination, if the vehicle
or the Vehicles version has no autopilot, or if the route has already ended. Getting out stops the waiting.

It gives control back, and chat says why, when:

| Event | Vehicle |
|---|---|
| The driver presses W, A, S or D | Does what the key says |
| The route ends | Has already braked to a stop |
| The route is lost | Brakes to a stop |
| It has no room to turn round | Is already stopped |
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
  That rounds its corners. The part near the vehicle is then moved round what stands in the way (4.4).
- **Steering.** Aim at the path 4 blocks plus 6 ticks of travel ahead, and past its end in a straight line. The
  steering share is the angle to that point over what the vehicle can turn in 5 ticks. Progress along the path never
  goes backwards, because in a hairpin the lane just driven is as near as the one to take.
- **Speed.** The limit is the lowest of the autopilot speed, what each bend within braking distance allows,
  and what still lets it stop for the route's end or an obstacle. A bend of radius r, measured over
  6 blocks each side, allows 0.8 times the turn rate (in radians a tick) times r. A right angle between two roads 10
  wide is taken at about 8 blocks a second. While it is still turning, the point it steers for counts as a bend too, at
  0.5 times the turn rate, or it would speed up half-way round a hairpin.
- **Braking distance** is planned with 0.8 of the brakes: `speed² / (2 × 0.8 × braking)`. For a car at 25 blocks a
  second, about 50 blocks.
- It never asks for reverse.
- **Turning round.** It does this at a dead end, when it starts facing the wrong way, and when a new route goes back the
  way it came. It brakes to a stop in its lane, at a dead end with 3 blocks left ahead of its nose, then steers for the
  lane going back, to the left across the road. Vehicles turns a vehicle at any speed, so it needs no reverse: it swings
  round within about 2 blocks of where it stands. A wall across the last 48 blocks of a dead end is taken as the end. If
  it is held for as long as anything else that blocks it (section 3), it gives the controls back and says there is no
  room. A hairpin from one road into another is an ordinary bend, whatever the turn message calls it.

### 4.3 Obstacles

Every 4 ticks, look along the lane for the braking distance. A vehicle, player or other living entity within
half the vehicle's width plus half a block of the lane, and within 3 blocks of its height, is an obstacle. The
vehicle stops 3 blocks short of it and drives on when it moves. Its own riders do not count, and
nothing behind its nose does, so neither does what it tows. The margin is half a block because two cars
passing on a 6-block street are only 3 blocks apart, centre to centre.

### 4.4 Walls, fences and posts

The road map knows where a road runs, not what stands on it. Driven by the map alone, about 3 in 4 trips across
Reveille ended against a wall, a railing or a post.

- **Looking.** Every 16 blocks, `LaneFitter` reads the blocks along the lane for the braking distance plus 48, up to 6
  blocks either side. It asks for collision shapes, as Vehicles does, and never loads a chunk: what is not loaded is
  taken as clear until it is.
- **What counts.** More than 1 block above the floor is a wall, so a kerb is not and a fence is. So is a gap narrower
  than the vehicle, a drop of more than 2 right across, and leaves over the road that one end of the vehicle would
  touch while the other stands on a step.
- **Moving over.** It takes the cheapest way past: a wall costs most, then having less than a block free at
  either side, then an edge, then being out of the lane. It moves half a block over in 3, and starts early enough to
  be straight when it gets there. Each move costs something too: a line that weaves is hard to follow at speed.
- **Edges.** Slabs, kerbs and pavements can be driven on, but it keeps its sides off them, and half a block clear where
  there is room. An edge is a difference of more than a quarter of a block across the vehicle, beside it, or from the
  road. The road's level is the lowest ground within a block of the lane, since the map sometimes has the lane on the
  kerb.
- **Speed.** At most 10 blocks a second with something within a block of its side.
- **No way past.** It stops 3 blocks short, looks again every second, and gives control back after 10.

The map's own faults were corrected from the blocks (driving directions spec, 4.1): heights, and roads no car gets through.

While autopilot drives, the trail and the arrow are hidden. They come back when it stops.

## 5. Errors and older versions

- An older Vehicles without these methods: `/gps auto` says this server's Vehicles version has no autopilot.
  Directions checks once at start-up. Road guidance is unaffected.
- A reload of either plugin ends every autopilot. `/directions reload` and a new trip tell the driver they have the
  controls.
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

- **Against Reveille's blocks, by hand:** 300 random trips replayed over the world save with Vehicles' collision rules.
  The world is not in the repository, so this is not part of the test suite. On 2026-12-19, of trips
  that need no closed road, 261 finished, 24 stopped because they saw no way on, and 15 got stuck. By the map alone, 68
  finished. With closed roads allowed, 227 finished.
- **Turning round, the same way:** 900 trips on 2026-12-20. Before, 111 ended where they had to turn round or at a
  hairpin; now 1 does, and 708 finish in place of 648. 80 stop because they see no way on (42 before) and 75 get stuck
  (63 before), leaving out those that start in a wall: more trips get far enough to.
- **Edges, the same way:** three sets of 300 trips on 2026-12-20. Driving within half a block of a raised edge fell from
  about 4.0% of the time to 1.1%, and driving on one that flat road beside it would have avoided from 0.75% to 0.5%.
  Finished trips stayed about the same.

## 8. Known limitations

- It can still touch a post in a tight corner, and gets stuck there in about 1 trip in 14 (63 of 900, without those that
  start in a wall).
- From a hairpin onto road 1133, near 4092, 1098, it often stops before an arch it would fit through (about 25 trips in
  900). Backing up to line up would need reverse.
- The trail shown to other drivers follows the map's lane, not the one moved round walls.
- It does not give way at junctions or obey signals. It only brakes for what is already in its lane.
- Some slip roads are not marked one-way and 17 joins in the road file are guesses. Autopilot will follow a
  wrong one until it is blocked. A driver would have noticed.
- It may reach the route's end in a lane, not a parking space, because the road file has no parking.
- A vehicle that is towing cuts corners. A server can leave autopilot off for towing vehicles.
- The constants in 4.2 and 4.4 were chosen by simulation, not yet by driving.

## 9. Alternatives not chosen

- **Moving the vehicle along the route directly.** Smoother, but it would pass through other vehicles and
  ignore fuel and damage.
- **All of it in Vehicles.** Vehicles would then need the road network and route search that Directions has.
- **The settings in Directions.** Vehicle names would be repeated in a second plugin and go stale there.
