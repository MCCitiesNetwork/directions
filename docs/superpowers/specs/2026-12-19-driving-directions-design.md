# Driving directions

**Status:** approved, 2026-12-19. Builds on the walking-trails design
(`2026-10-02-walking-trails-design.md`), which still governs everything on foot.

## 1. Problem and goals

A player in a vehicle gets no useful guidance. `GuidePolicy` starts no search while a player is in a
vehicle, and its 40-block trail would last a car under two seconds. We now have a road network for
Reveille (`road-network/reveille-roads.json`): 134 km of road with one-way streets, roundabouts and
divided highways marked.

**Goal.** `/gps` and `/compass` guide a player in a road vehicle along real roads, turn by turn.

**Success criteria**

- A route never uses a one-way road backwards and never uses a footpath.
- The label under the arrow names the next turn in time to take it at 36 blocks a second, the top speed
  of the fastest cars Vehicles ships.
- After a missed turn, a new route appears within 2 seconds of the player leaving the old one (6.1).
- Getting out of the vehicle brings back the walking trail. Getting in brings back the road route.
- One route search on Reveille's network takes under 5 ms.
- Without Vehicles, without a road file for the world, or with `driving.enabled: false`, the plugin
  behaves exactly as it does today, apart from the height shown on foot (6.4).

**Non-goals.** Street names, traffic, speed limits, lane-by-lane guidance, driving as part of a bus or
train trip, routes across worlds, finding a place to park, lifts, and
vehicles that are not from the Vehicles plugin.

## 2. Approach

The road file becomes a directed graph. A route is found once, start to finish, over the whole graph,
because 944 junctions and 1,390 road segments are small enough to search in full. A guide follows the
route each tick, works out the next turn, and asks for a new route when the player leaves it.

**Rejected**

- **A `/drive` command.** Players would have to know it exists, and `/gps` would still fail them in a
  car.
- **Making walkers prefer roads.** The walking design takes the shortest walkable route on purpose.
- **Finding roads from loaded chunks while driving.** Only nearby terrain is loaded, and block types
  cannot show which way a street runs.

## 3. Who gets road guidance

A session started by `/gps` or `/compass` is in one of three modes, checked every tick:

| Player | Mode | Guidance |
|---|---|---|
| Not in a vehicle | on foot | Walking trail, as today |
| Driving or riding in a Vehicles vehicle that travels on land | driving | This design |
| In anything else: aircraft, boat, train, minecart, horse | other | Straight arrow, as today |

- Passengers get the same guidance as the driver. They can have a destination of their own.
- Changing mode drops the old guide and starts a fresh one from where the player is.
- `/directions` trips are unchanged, including their walking parts.

### 3.1 The Vehicles API

Directions reads the Vehicles plugin only through `vehicles-api`:

- `VehiclesApi.drivenBy(player)` finds the driver's vehicle.
- `VehiclesApi.vehicleOf(player.getVehicle())` finds a passenger's vehicle.
- A new read-only method says what the kind travels on:

```java
/** What a kind of vehicle travels on. */
public enum VehicleTerrain { LAND, WATER, AIR, RAIL }

// in VehicleKind
@NotNull VehicleTerrain terrain();
```

| Movement in the kind's file | Terrain |
|---|---|
| `GROUND`, `HOVER` | `LAND` |
| `SURFACE`, `SUBMERSIBLE` | `WATER` |
| `ROTOR`, `FREE_FLIGHT`, `WINGED`, `FALLING` | `AIR` |
| `RAIL` | `RAIL` |

The hoverbike counts as land because it drives like a ground vehicle. The public enum is separate from
the plugin's internal `MovementType`, so movement types can still change without breaking other plugins.
The method goes into Vehicles 1.1.0, which is not yet released, so it adds to the API without a version
bump.

**Building against it.** The Vehicles repository is private, no release of `vehicles-api` is published, and
this repository is public, so the jar is not committed here. The `vehiclesApi` source set declares by hand
only the types and methods `VehiclesBridge` calls. It is `compileOnly`, so it never reaches the plugin's jar
and a fresh clone builds. Replace it with the Maven dependency once Vehicles publishes one.

**Running without it.** Vehicles is an optional dependency in `paper-plugin.yml` (`required: false`,
`load: BEFORE`, `join-classpath: true`). One class, `VehiclesBridge`, touches its types, and it is only
loaded when Vehicles is enabled. If the installed Vehicles is too old to have `terrain()`, the bridge
catches the `LinkageError`, logs one warning that names the version needed, and turns driving off until
restart.

## 4. Road data

### 4.1 File

`plugins/Directions/roads/<world name>.json`, one per world, where `<world name>` is the Bukkit world
name. For example, the world `Reveille` uses `Reveille.json`.

```json
{
  "version": 1,
  "nodes": [[id, x, y, z]],
  "roads": [{
    "id": 1, "from": 915, "to": 914, "oneway": false, "width": 10,
    "kind": "road", "roundabout": false, "guessed": false,
    "points": [[x, y, z]]
  }]
}
```

- `points` run from `from` to `to`, and include both ends. `y` is the road's top block.
- `kind` is `road` or `highway`.
- `guessed` marks a join that could not be confirmed from the map or the world save.
- `closed` is optional. `true` means no car gets through, for bollards or a wall.
- `width` is in blocks. 0 means it could not be measured, and is read as 6.
- Footpaths, and junctions that only footpaths use, are left out.

`road-network/scripts/plugin_roads.py` writes this file from `reveille-roads.json`. Reveille's is about
400 KB. The jar does not include it, because roads belong to a server's map and not to the plugin.

**`reveille-roads.json` is the master copy.** The files used to trace it were temporary, so later
corrections are made to it directly. Heights and `closed` come from the blocks of the world save, by
`road-network/scripts/heights.py`: run it again after adding a road or when the map changes.

### 4.2 Loading

Files are read at startup and on `/directions reload`, like `config.yml`. A file is rejected as a whole
if its version is unknown, a number is missing or not finite, a road names an unknown node, or a road
has fewer than two points. A rejected file logs one warning with the file, the road and the reason, and
that world has no road guidance. A half-loaded network would send players the wrong way, which is worse
than none.

## 5. Finding a route

### 5.1 Start and end

**Start.** Candidates are the roads within 24 blocks of the player, measured horizontally, whose height
at that point is within 5 blocks of the player's. The height check tells a bridge from the road under
it. Each candidate costs its distance. If the player is moving, a direction more than 90° from their
heading is not a candidate unless nothing else is. A one-way road is only a candidate in its own
direction.

If the player is on one of these roads, or within 8 blocks of its edge, the others are dropped. Otherwise a
car that has just missed a turn would be sent down the street behind it.

If no road is that close, the player is *off the network*: see 6.4.

**End.** The route ends on the road with the shortest *walk* to the destination, not the road nearest on
the map. For an apartment, that is the street its entrance opens on to and not the alley behind it.

- The walk is measured over the whole-world walking graph, outward from the destination until it reaches
  roads, for up to 400 blocks of walking. A road counts as reached where the graph has ground beside it
  at the road's height.
- The graph groups the connected ground of each chunk, so a room and the street outside can both be in one
  chunk at one height. The street is the one that carries on along the road for 3 chunks or more.
- All roads within 12 blocks of the shortest walk are kept, up to 8, so the correct side of a street can
  win over a long detour. Each costs twice its walk.
- Highways are only candidates when nothing else is found, because nobody can stop on one.
- **Without a finished graph, or when no walk is found** (an island, a floor only a lift reaches, a
  locked lobby), the roads nearest the destination's bounds on the map are used instead, by the same
  rules.

This says where to leave the road, and nothing about where to park. The road data has no car parks.

### 5.2 Search

Dijkstra over *directed roads* rather than junctions, because a turn's cost depends on the road you
arrive by. Costs are in blocks:

| Part | Cost |
|---|---|
| Driving a road | Its length |
| Driving a road marked `guessed` | 1.5 × its length |
| Driving a road marked `closed` | 20 × its length |
| Turning 60° or more at a junction | 15 |
| Turning straight back where you arrived | Not allowed, except at a dead end or where every other road is closed: 60 |

Vehicles go equally fast on every road type, so the quickest route is the shortest one with few turns.
`guessed` roads cost more so that a confirmed way round is preferred, without ruling them out. `closed` ones are the last resort, because one of them is the only way into a district.

The route search runs on the main thread. Its data is immutable and in memory, and at this size a search is
far shorter than handing it to another thread and back. The limit in section 1 is checked by a test.
If a future network breaks that limit, the search can move to the existing walking pool because it has
no server dependencies.

The walk in 5.1 covers a graph of about 1.5 million nodes, so it runs on the walking pool, under the
walking search's own limits (`time-budget-ms`, `coarse.max-expansions`). It runs once for each
destination, and later searches for a missed turn reuse its answer.

**No route.** The player gets `driving.no-route` once, the straight arrow takes over, and the search is
tried again after 200 blocks or 10 seconds.

## 6. Following the route

### 6.1 Position and leaving the route

Each tick the guide finds the player's nearest point on the route, looking from 16 blocks behind the
last position to 96 blocks ahead. The window is wide enough for one tick's movement and short enough
not to jump to a later part of the route that passes close by.

A new route is searched for when either is true for a full second:

- the player is further from the route than half the road's width plus 8 blocks
- the player has moved 25 blocks or more backwards along it

Searches are at least 1 second apart. A move of more than 64 blocks in one tick counts as a teleport
and searches at once.

**Speed** is the distance moved over the last 10 ticks. It is measured from position, so it needs
nothing from the Vehicles API.

### 6.2 Turns

Turns are worked out once, when the route is found. At each junction, the angle is measured between the
road 12 blocks before it and 12 blocks after it, so a small bend right at the junction does not count.

| Angle | Instruction |
|---|---|
| Under 25°, no other way on within 35° of ahead | None |
| Under 25°, another way on within 35° of ahead | Keep left or keep right |
| 25° to 60° | Bear left or bear right |
| 60° to 150° | Turn left or turn right |
| Over 150° | Make a U-turn |

- A bend with no other road to take gets no instruction.
- **Roundabouts** become one instruction: "take exit 2". Exits are counted from where you enter,
  leaving out roads you could only arrive by.
- Junctions less than 15 blocks apart become one instruction, measured from before the first to after
  the last. Offset crossings and split junctions are drawn as two junctions but are one turn to a
  driver.

### 6.3 What the player sees

**Label under the arrow**, two lines:

> Turn left in 120m
> Town Hall · 1.4km left

- The first line shows the next turn once it is near, and "Continue for 900m" before that. Near means
  5 seconds away at the current speed, and at least 40 blocks.
- The turn is written out in full. Below 1,000 blocks distances are rounded to 10, and from there they
  show as `1.4km`. Below 10 blocks the first line is "Turn left now".
- The bottom line is the distance left by road plus the walk at the end.
- The speed and fuel that Vehicles shows in the action bar are not touched.

**Arrow.** Points to a spot on the route ahead of the player: 0.7 seconds at the current speed, between
8 and 30 blocks. It starts turning as the player should.

**Trail.** The existing trail particles, from the player to 4 seconds ahead, between 40 and 120 blocks,
with one particle every 2 blocks. These are sent as forced particles, since ordinary ones are not shown
past 32 blocks. On a two-way road the trail runs a quarter of the road's width to the right of the
centre line, at most 4 blocks, so it lies in the lane the player should use. On a one-way road it
follows the centre.

### 6.4 The two ends of a trip

- **Off the network at the start.** The arrow points straight at the nearest road, with "Head to the
  road" and the distance. Guidance begins when the player is within 24 blocks of it.
- **The end of the road route.** Within 15 blocks of it, the label changes to where the destination is:
  "On your left · 40m", or "ahead", "on your right" or "behind you", from where the player looks. The arrow points at the destination
  itself and the trail stops. Nothing tells the player to park, because the plugin does not know where
  they can.
- **Looking for somewhere to park.** From then on the player can drive where they like: no turns are
  given and no new route is searched for. Road guidance starts again only if they get more than 200
  blocks from the route's end.
- **Getting out** starts the walking trail from wherever that is.
- **A destination above or below.** When its region lies wholly above or below the player and there is no
  walking route to follow, the label adds the height: "16 blocks up". It gives blocks and not floors,
  because the plugin does not know where a building's floors are. Less than 2 blocks is not shown. This also
  applies on foot.
- **Close already.** If the destination is nearer than 40 blocks in a straight line when the route is
  asked for, no road route is made and the straight arrow is used, until the player is more than 200 blocks
  from it.
- **Arriving** is decided by `ArrivalPolicy`, as today. Driving into the destination region counts.

## 7. Code layout

```
drive/                       pure Java, no Bukkit imports
├── RoadNetwork              immutable nodes and directed roads; nearest-road lookup
├── RoadNetworkReader        JSON to RoadNetwork, with every check in 4.2
├── RoadPosition             a point on a directed road: road, distance along it, offset
├── RoadSearch               the search in section 5
├── RoadRoute                the route's line, length and turns; nearest, ahead, remaining
├── Turn, TurnKind           one instruction: where it is, its kind, the roundabout exit
├── TurnPlanner              turns from the roads of a route (6.2)
├── RoadEnds                 which roads are the shortest walk from the destination (5.1)
├── DrivePolicy              state machine: following, off route, off network, failed, finished
├── DriveSettings            validated `driving:` section
├── DriveReadout             what the label, arrow and trail should show now
├── TravelMode               ON_FOOT, DRIVING, OTHER
├── LandVehicles             asks the bridge, and stops if Vehicles is too old
├── Point, Line, Angles, Road, DirectedRoad, RoadEnd, Bearing, HeightHint, Distances
└── bukkit/
    ├── RoadNetworks         the networks by world; loads and reloads files
    ├── DriveGuide           one per driving session; the driving counterpart of WalkGuide
    ├── DriveLabel           turn and distances to the label's text, from messages.yml
    └── VehiclesBridge       the only class that uses vehicles-api
```

**Changed files**

- `NavigationService`: picks the mode for `/gps` sessions and takes the arrow target, label and trail
  from whichever guide is active.
- `Session`: holds a `DriveGuide` beside the `WalkGuide`.
- `TrailRenderer`: takes a list of points and a length, so both guides can use it.
- `ParticleStyle`: gains a forced variant of `spawn`.
- `DirectionsPlugin`, `ConfigLoader`, `config.yml`, `messages.yml`, `paper-plugin.yml`,
  `build.gradle.kts`, `README.md`.

JSON is read with Gson, which Paper provides, so the jar gains no library.

## 8. Configuration and text

```yaml
# Road guidance for /gps and /compass while in a land vehicle from the Vehicles plugin.
# Needs a road file for the world: plugins/Directions/roads/<world>.json
driving:
  enabled: true
  # How many seconds before a turn the label announces it. 2-15.
  turn-warning-seconds: 5
  # How many seconds of road ahead the trail covers, up to 120 blocks. 1-10.
  trail-seconds: 4
```

A value out of range is reported at load and its default is used, as for `walking-paths`. The other
numbers in this document are constants in the code: each one depends on the others, and nobody has asked
to change them.

All text is in `messages.yml` under `driving:`: one key for each kind of turn, plus `continue`, `turn-now`,
`head-to-road`, the four sides for the end of a route, `up`, `down`, `no-route` and the label's layout. Servers that already have a `messages.yml`
need no change, because missing keys come from the bundled file.

`/directions debug walk` gains one line: the roads loaded in the player's world, and the slowest route
search.

## 9. Conventions

| Area | Skill |
|---|---|
| `driving:` section, road files | `configuration` |
| Turn and status text | `localisation` |
| Search on the main thread, files read at load | `threading` |
| Unit tests, in-game checks | `testing` |
| Directions 2.3.0: new feature, nothing removed | `release` |

There are no new commands or permissions, no stored data and nothing to migrate.

## 10. Errors

| Problem | Result |
|---|---|
| No road file for the world | No road guidance there; nothing logged |
| Bad road file | One warning; no road guidance in that world |
| Vehicles missing | No road guidance; nothing logged |
| Vehicles too old | One warning; driving off until restart |
| Bad `driving:` value | One warning; the default is used |
| No route to the destination | One message; straight arrow; tries again |
| Vehicle destroyed or player thrown out | On foot from the next tick |
| Player changes world | The guide is dropped, and starts again if the new world has roads |
| Reload during a drive | Guides are dropped and rebuilt on the next tick |

## 11. Testing

**Unit tests** (JUnit 5, pure Java)

- `RoadNetworkReader`: a good file, and one test for each reason to reject a file.
- `RoadSearch`:
  - never drives a one-way road backwards and never turns back except at a dead end
  - matches a plain brute-force search on a few hundred small random networks
  - prefers fewer turns when lengths are close, and a confirmed road over a guessed one
  - starts on the bridge or the road beneath it according to height
  - follows the player's heading when they are moving
- `TurnPlanner`: each row of the angle table, a fork, roundabout exits including an arrive-only road,
  an offset crossing that becomes one turn, and a bend that gets no instruction.
- `RoadRoute`: nearest point, distance left, look-ahead, and a route that passes close to itself.
- `DrivePolicy`, with a fake clock: leaving the route, going backwards, teleports, time between
  searches, retries, and the end: driving round nearby gives no turns and no search, and going 200 blocks away
  starts guidance again.
- `RoadEnds`: a building with its door on the far side from the nearest road ends on the door's street; an
  upper floor reached by stairs does too; no graph, no walk and only-highway cases fall back as in 5.1.
- **Simulated drives** on a small test city at 8, 20 and 36 blocks a second: the car arrives, every turn
  is announced in time, and a missed turn recovers within 2 seconds.
- **The real network.** A check run against Reveille's road file: routes between 200 seeded pairs of
  junctions exist wherever the one-way streets allow, none breaks a one-way street, and each search is
  under 5 ms.
- The existing purity test also covers `drive/`, except `drive/bukkit`.

In Vehicles: one test that every `MovementType` gives the terrain in 3.1, so a new movement type cannot
be added without choosing one.

**In-game checks** on the dev server with Reveille and Vehicles:

1. Drive across the city with `/gps`: turns are announced in time and match the roads.
2. Miss a turn on purpose, and drive the wrong way up a one-way street.
3. Use a roundabout, a highway slip road and a tunnel under another road.
4. Get out halfway and get back in.
5. Ride as a passenger, with a different destination from the driver's.
6. Fly a helicopter: straight arrow only.
7. Repeat check 1 on Bedrock, and read the label at top speed on Java.
8. `/gps` to an upstairs apartment whose entrance is not on the nearest road: the route ends on the
   entrance's street, driving round the block gives no nagging, and the trail leads up the stairs.
9. Start the server without Vehicles, and then with no road file: everything works as before.

## 12. Delivery

1. Vehicles: `terrain()` and its test, on its own branch from `main`.
2. Directions: built on `feature/driving-directions`, which starts from `feature/walking-trails` with
   `main` merged in.
3. `road-network/` is committed on its own (5.7 MB, mostly the map image), so the road data and the
   scripts that made it are kept. The 1.3 GB world backup beside it is not committed.

## 13. Known limitations

- **Car parks are not known**, so the player finds their own place to park. If car parks are ever marked
  in the road data, a route could end at one.
- **Lifts are not known to the walking trail**, including EasyElevators' blocks. Where a lift is the only
  way up, the route ends at the nearest road and the player gets the straight arrow and the height. This
  affects everyone on foot, so it is a project of its own.
- **Iron doors count as walls**, as they do for the walking trail today, because the plugin cannot know
  who may open one.
- **The road data is a snapshot** of the world on 2026-12-19. New or moved roads need a new file.
- **17 joins are guesses.** They are marked in the file and avoided where possible, but a route may
  still use one.
- **Most highway slip roads are not marked one-way**, so a route could use one backwards. This is the
  most likely cause of a wrong route. It is fixed in the road file and needs no code change.
- **Two road ends near (2500, 5100) are cut off** from the rest. Trips to or from them fall back to the
  straight arrow.
- **Lanes are worked out from the road's width**, so the trail can sit slightly off a painted lane.
- **Exit numbers** depend on the roundabout being drawn correctly in the road data.
- **No street names**, because the data has none. The format can take a `name` later without a new
  version, since unknown fields are ignored.
