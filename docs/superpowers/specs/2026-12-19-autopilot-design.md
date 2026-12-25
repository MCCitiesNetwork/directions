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
| It cannot get on, after backing up to try again (4.5) | Is already stopped |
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

- **Path.** The lane of the whole route, a point every block, with each point averaged with the 7 either side.
  That rounds its corners. With 5 it was slower in them and arrived no more often; from 9 on it cut too many.
- **Place in the lane.** On a two-way road, 2 blocks free between its side and the road's edge, but no nearer the middle
  than 0.3, and no further out than the middle of the lane. In the middle of the lane of a road 8 wide, a car had less
  than a block free at the edge. The trail still shows the middle of the lane. Where the road file gives a road's
  `lanes`, each way drives there instead, whatever its width (4.8).
- **Near the vehicle.** That line is then moved round what stands in the way (4.4).
- **Steering.** Aim at the path 2.4 blocks plus 5 ticks of travel ahead, and past its end in a straight line. The
  steering share is the angle to that point over what the vehicle can turn in 3 ticks. Further ahead it cut corners into
  posts, and nearer it weaves. Along a way that was searched for (4.5) it is 1.5 blocks plus 3 ticks. Progress along the
  path never goes backwards, because in a hairpin the lane just driven is as near as the one to take.
- **Speed.** The limit is the lowest of the autopilot speed, what each bend within braking distance allows,
  and what still lets it stop for the route's end or an obstacle. A bend of radius r, measured over
  6 blocks each side, allows 0.8 times the turn rate (in radians a tick) times r. A right angle between two roads 10
  wide is taken at about 8 blocks a second. While it is still turning, the point 4 blocks plus 6 ticks ahead counts as a bend too, at
  0.64 times the turn rate, or it would speed up half-way round a hairpin.
- **Braking distance** is planned with 0.8 of the brakes: `speed² / (2 × 0.8 × braking)`. For a car at 25 blocks a
  second, about 50 blocks.
- It only reverses to get free (4.5).
- **Turning round.** It does this at a dead end, when it starts facing the wrong way, and when a new route goes back the
  way it came. It brakes to a stop in its lane, at a dead end with 3 blocks left ahead of its nose, then steers for the
  lane going back, to the left across the road. Vehicles turns a vehicle at any speed, so it needs no reverse for this: it swings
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
- **What counts.** More than 1 block above the floor is a wall, so a kerb is not and a fence is. A fence is one from a
  slab or a kerb too, although its top is no more than a block higher there. Only a wall set into the road, with road on
  two sides of it at its own level, is a bump. So is a gap narrower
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
- **No way past.** See 4.5.

The map's own faults were corrected from the blocks (driving directions spec, 4.1): heights, and roads no car gets through.

While autopilot drives, the trail and the arrow are hidden. They come back when it stops.

### 4.5 Where moving over is not enough

`LaneFitter` only moves the lane sideways, and looks at a slice across the vehicle at a time. It does not see that a long
vehicle swings its ends out in a bend, or that it cannot follow two moves close together.

- **Trying the line.** After each look, `VehicleBody` stands the whole vehicle at each point of the line, facing along it,
  with 0.1 of a block to spare. The first point it does not fit at is the wall to brake for. A place more than 1.6 above
  the road counts as one: it would be climbing over something.
- **Searching.** `WaySearch` then looks for a way past: A* over places half a block apart and 24 headings, with the whole
  vehicle tried at each. It goes only forwards, in bends of about 2 blocks' radius, no further than 7 from the line, and
  must end at the road's height, as another road may run below. It looks for a way with 0.25 to spare first, then 0.1,
  then none. It runs on the search threads on a copy of the blocks (`BlockPatch`), and the vehicle drives on meanwhile,
  braking for the wall. The way starts up to 24 blocks before it, and is driven at no more than 14 blocks a
  second where it has 0.25 to spare, and 7 where it has less. At 7 throughout, it crawled over open road.
- **Standing before a wall**, it looks again every second and searches from where it is.
- **Backing up.** When it has pushed for a second without moving, or has not moved for a second at what the vehicle says is speed, or has stood before a wall for two, it backs up as far as
  6 blocks and searches from there: before a wall once, and when stuck up to 3 times within 12 blocks. It does not back into
  blocks, vehicles or anyone on foot, and so not with a trailer.
- **Giving up.** After 10 seconds before a wall, when backing up has not helped, or after 20 seconds within a block.

Replayed over 900 trips on the world's blocks, leaving out those that start in a wall (2026-12-20). The test car is 4.6
blocks long and 2.24 wide; the recorded one is the car of the drives in 4.6, 4.9 long and 2.32 wide. Both drive at 1.015
blocks a tick.

| | Test car, before | Test car, now | Recorded car, before | Recorded car, now |
|---|---|---|---|---|
| Trips | 864 | 864 | 862 | 862 |
| Arrive | 691 | 830 | 698 | 832 |
| Give up before a wall or stuck | 172 | 34 | 162 | 30 |
| Places where it touches something | 198 | 152 | 209 | 142 |

The last line counts those that start in a wall too. "Before" ended 1 or 2 more trips in other ways. For the test car,
searches took 2 to 3 ms mostly, up to 49 ms for 19 in 20, and 407 ms at most.

The place in the lane, the rounder corners and the faster ways came after a recorded drive on 2026-12-20 that was slow and
near the edge. Over 1,800 trips with the recorded car they cut the time spent slow (under 12 blocks a second) from 14.6% to
8.1%. 1,636 of 1,715 arrived, for 1,628 before, and it touched something in 326 places, for 270. Going round bends at more
of full lock was no faster and touched more.

The world save gives a block in its default state by name only, and a slab's default is the bottom one. Replays before
this one took those slabs for full blocks, and trapdoors for nothing. With both put right, the blocks agree with the
heights recorded in the drives. It changed little: 827 of the test car's trips arrived before, and 839 after.

### 4.6 Recording drives

The replay, and any driving line proved with it, is only as good as its copy of how Vehicles moves a vehicle. So with
`driving.record-autopilot` on, off by default, `DriveRecording` writes what the autopilot saw and asked for at every tick to
a file in `plugins/Directions/drives/`. `DriveComparison` (`./gradlew compareDrive`) gives the simulated vehicle the same
controls from each tick, and says how far it is out one tick and 20 ticks on, and where most.

- The rows are collected on the main thread, and made into text and written on the files thread every 5 seconds.
- The first drives, on 2026-12-20, had the simulated vehicle right to within 0.02 of a block after 20 ticks in the open
  for 95% of the one that arrived. At steps it is not: the Vehicles plugin can leave a vehicle between a slab and the block
  after it, where the server holds it while it still says it has its speed.
- A file has no name or id of the driver in it, but does show where a vehicle went and when. The newest 20 are kept.
- The route is recorded as road numbers, so a replay needs the road file of that day.


### 4.7 Checking every lane and turn

`./gradlew checkRoads` drives every lane of a world's roads, and every turn from one road into the next, with the
autopilot over a copy of the world's blocks. It says where a vehicle does not get through, touches something, or has to
search for a way (4.5). It is a tool in the test sources, run by hand: the world is not in the repository.

- **Pieces.** A lane is a road one way, end to end. A turn runs from 48 blocks before a junction to 48 after it, on from
  each road along each other, and back only at a dead end, as the route search allows (driving directions spec). Before a
  road shorter than that, it runs up along the road that leads most straight into it. Closed roads are left out.
- **Driving.** Each piece starts at the autopilot's speed, in its place in the lane, or up to 10 blocks on where the
  vehicle does not fit there. Searches come back 6 ticks later, about as on a server. `VehicleBody`, with nothing to spare,
  stands in for the blocks of the game: a move into something slides along it, or is stopped there and counts as a touch.
- **Sizes.** The recorded car (4.9 by 2.32, at 1.015 blocks a tick) and a lorry (8 by 2.5, at 0.7).
- **Verdicts.** It starts in a wall, fails (does not arrive), touches, crawls (drives a searched-for way), or passes. Each
  piece's worst moment is written to `build/reports/road-check/<world>.csv` with where it was, its slowest speed after it
  had its speed, and its time on a way. The log groups what goes wrong within 16 blocks into places, the worst first.
- **Blocks.** Read from the save's region files: zlib, gzip or none. Collision heights are by block name, as there is no
  server: slabs by their type, a bottom slab when the save gives a name alone; fences, walls and closed gates 1.5;
  carpets, snow and closed trapdoors their own heights; plants, signs, torches and the like nothing; everything else a whole
  block. A chunk it cannot read is taken as clear, and the log says how many there were.

Over Reveille's save of 2026-12-19, in 2 minutes: of 8,005 pieces, the car passed 6,951, crawled on 512, touched
something on 289 and failed 189, with 64 that it could not start in. The lorry passed 6,624. The junction at 2845, 3340
of 4.5's recorded drive is one place: the turn from road 11 into 513 crawls, and the lanes fail at the posts. Until then `run/` held
a copy from 2026-10-10, in which some roads of the road file were still grass; it now holds the save of 2026-12-19, and
`-Psave` points the tool at another.

### 4.8 Roads with a divider

Some two-way roads have a divider down them: a strip of slabs a block wide, often with posts on it. 4.2's place in the
lane comes from the road's width alone, and the line in the road file may sit on the divider's edge. On road 1393, 7 wide
with two lanes of 3, the car going north stood on the divider and ran into its first post. Moving the lanes out for all
roads, or moving every road's line onto the middle the blocks show, made as many pieces worse as better.

So `./gradlew measureLanes` finds these roads in a world save and writes `road-network/<world>-lanes.json`: for each,
how far right of the line each way's lane runs, the middle of its own carriageway. `plugin_roads.py` puts them in the road
file as `lanes`, which the plugin reads where it is there and older files do without. Across a road every quarter block,
along it every block, leaving 6 at each end: the road's level is the lowest top within its width, leaving out holes; a
divider is up to 3 wide, more than 0.3 above the road, within 1.5 of the line, with the road's level either side; each
carriageway runs out to the first thing that is not the road's level, and must be 2 wide. A road is divided where half
its looks show one. Within 0.2 of the level is the road, as paths are a sixteenth lower than the blocks beside them.
Further than 1.5 from the line, slabs on wide roads mark lanes, and taking them as dividers made those roads worse.

A carriageway must also end at an edge within the look: on a road mapped far wider than it is, one ran on across a
square as high as the road. Over Reveille that is 12 roads. With their lanes, of the same 8,005 pieces, the car failed
177 (was 189) and passed 6,964 (was 6,951); 29 pieces did better and 8 worse, mostly turns where the lane moves from a
measured road to the next.

The worst place, at 3775, 3854, was put right in the road file by hand: road 930, a paved square, met roads 62 and 931
across a kerb with a fence along it, so it is closed; and 61, 62 and 891 are 9 wide between their kerbs, not 16 to 18.
With that as well, the car failed 164 and passed 6,973. The next worst, at 3662 to 3702, 500, was a square with iron
bars and walls across both ends, which roads 423, 1326 and 44 crossed; they are closed. Heights were then taken again
from the save of 2026-12-19, as some, like road 1095's, were 3 blocks low; that closed 519, 815, 1062 and 1099 and opened
533 and 1342. The car then failed 127 and passed 6,976. Then: 984 and 1147, an arcade 3 wide between pillars, are
closed; and at 3558, 5366 road 216 met the junction across a wall from ground a block higher, so it is closed, with 463,
now joined only to closed roads, and the junction is moved onto the middle of the road with 1074 narrowed from 25 to
10. The car then failed 116 and could not start 44. Then 1015 and 165, which met their junctions across a verge of
trees, are closed, and 164, 166, 777 and 778, all 16 or so on the map, are 9 wide: the car failed 104, could not start
39 and passed 6,980. Those widths were all the road at its own level, out to the first kerb either side, so the
same was measured for every road, across it every quarter block and along it every block: 21 more roads had both kerbs
in 60% of their looks and were 3 or more narrower than the map, and took the measured width. Road 849 is left out: its
measure was one side of a divider, and narrowing it made 4 pieces worse. The car then failed 98 and passed 6,989. Last, 1230, a copy of one-way 1229 run back into a junction it could not
leave, and 1161, through a stall with room for one car beside it, are closed, and 1229 is moved onto the middle of its
road: the car failed 96 and could not start 31, of 8,005 pieces. What is left is spread over about 70 places with one to
three pieces each.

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
  3.1 blocks, never reverse on an open road, and stop within 4 blocks of the end. Obstacles ahead, crossing and beside the lane.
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
- The three results above are from before the replay read slabs and trapdoors properly (4.5).

## 8. Known limitations

- It still touches a post or a wall now and then, and gives up in about 1 trip in 25 (34 of 864), or 1 in 29 for
  the recorded car (30 of 862).
- A vehicle 8 blocks long does worse: about 1 trip in 8 does not arrive (102 of 841).
- The replay moves vehicles by a copy of the rules in Vehicles, not by that plugin's own code.
- `checkRoads` says where the roads go wrong; only the lanes of divided roads (4.8) are put right in the road file from
  what the blocks show. Nothing routes round the rest.
  Its collision heights are by name, and a block it does not know is a whole one.
- Where posts stand in the lane at a junction, as at 2840, 3339, it slows right down to find a way round them.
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
