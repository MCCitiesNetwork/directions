# Directions

Transit directions for Paper Minecraft servers, using WorldGuard regions as stops and destinations.

## Commands
- `/directions <region>` - the way to a WorldGuard region by bus and train
- `/directions stop` - ends the trip
- `/directions reload` - reads the config files again. If one has a mistake, nothing changes and the console says why
- `/directions debug walk` - walking and road search statistics
- `/directions walk build <world>`, `/directions walk build stop` - see Whole-world routing
- `/gps <region>` - straight to a region; `/gps auto` - autopilot; `/gps stop`
- `/compass <x> [<y>] <z>` - straight to coordinates; `/compass transit <x> [<y>] <z>` - by bus and train; `/compass stop`

## Permissions
| Permission | Lets a player use | Default |
|---|---|---|
| `directions.command.directions` | `/directions <region>` | everyone |
| `directions.command.gps` | `/gps <region>` | everyone |
| `directions.command.gps.auto` | autopilot, with `/gps` or `/compass` | everyone |
| `directions.command.compass` | `/compass` | everyone |
| `directions.command.reload` | `/directions reload` | op |
| `directions.command.debug` | `/directions debug walk` | op |
| `directions.command.walk.build` | `/directions walk build` | op |

## Upgrading to 3.0
**The permissions have new names, and the old ones do nothing.** Change both what you grant and what you deny: a group
that was denied `gps.autopilot` can use autopilot until it is denied `directions.command.gps.auto`.

| Old | New |
|---|---|
| `directions.use` | `directions.command.directions` |
| `directions.reload` | `directions.command.reload` |
| `directions.debug` | `directions.command.debug` and `directions.command.walk.build` |
| `gps.use` | `directions.command.gps` |
| `gps.autopilot` | `directions.command.gps.auto` |
| `compass.use` | `directions.command.compass` |

`lang.yml` is now `messages.yml`. Your messages are copied to it on the first start. `arrow-label-format` and
`gps-arrow-label-format` moved from `config.yml` to `navigation.arrow-label` and `navigation.gps-arrow-label` there; the
old ones still work until `messages.yml` has the new ones.

## Configuration
Your files are never changed once they exist. `defaults/` holds the current version's own copies, so
`diff defaults/config.yml config.yml` shows what is new. The console lists the settings your files lack, and their
defaults are used. Every message is in `messages.yml`.

- `transfer-penalty`: extra cost for transit hops
- `max-walking-distance`: max static walking edge distance
- `stop-arrival-buffer`: 2D buffer for configured stops only
- `next-stop-notify-distance`: when to emit "get ready" messages
- `departure-clearance-radius`: distance required from previous stop before advancing
- `coordinate-arrival-radius`: distance to a coordinate destination before navigation completes
- `walking-transfer-policy`:
  - `shared-mode-only` (recommended)
  - `strict`: allows walking edges regardless of stop mode

## Walking trails
Every walking part of a trip gets a particle trail along the real walking route: from where you
start to the first stop, between stops when a transfer is on foot, from the last stop to your
destination, and the whole way for `/gps` and `/compass`. Rides between stops get no trail.

- The trail is visible only to the navigating player and covers the next 40 blocks ahead; a
  brighter pulse travels along it toward the goal. The arrow points along the trail.
- Routes are computed from terrain that is already loaded around you, in a window of about 160 ×
  160 blocks, and extended as you walk, so a trip can span the whole world. Chunks are never
  loaded for this.
- The walker steps up one block, drops up to three, swims, climbs ladders and vines, and opens
  doors and gates. It never crosses fences, walls, panes, lava, fire, cactus or magma.
- While a route is only partly known, the label under the arrow shows `~` before the distance (add
  `<approx>` to a custom `navigation.arrow-label` to get this).
- When the route is extended or re-planned, the new route keeps you going the way you were headed
  unless turning back saves a lot. The search only sees about 80 blocks in each direction, so along a river or
  wall it may follow the bank for a while before finding the crossing.
- If no route can be found nearby, you get one message and the straight arrow, and it retries as
  you move.

Configure it under `walking-paths:` in `config.yml`; `enabled: false` restores the plain arrow.

### Whole-world routing
The search window only sees about 80 blocks in each direction, so it cannot know where a river has a bridge or
where a wall ends. The optional whole-world graph records how the walkable parts of each chunk
connect. With it, routes head for bridges and gaps the window cannot see.

- Build it with `/directions walk build <world>` (permission `directions.command.walk.build`). It runs in the
  background. Check progress with `/directions debug walk`. A city the size of Reveille takes about
  55 minutes at the default rate and holds about one and a half million graph nodes, roughly 160 MB
  of memory and a 21 MB file. `/directions walk build stop` stops it and saves progress. Running
  `/directions walk build <world>` again, even after a restart, resumes where it stopped.
- The graph is saved in `plugins/Directions/walk/`, one `.coarse` file per world. It loads in the
  background on startup.
- It stays current by itself. Each chunk the trail reads updates that chunk in the graph, so
  WorldEdit changes appear within five minutes once a player's trail loads that chunk again. A world
  that was never built gets no graph from this.
- Until a build of the world has finished, or with `coarse.enabled: false`, routing works as before:
  the window search with the turn-back penalty.

Settings under `walking-paths.coarse:`
- `enabled` (default `true`): use the graph when a world has one.
- `build-chunks-per-tick` (default 4, 1 to 32): how many chunks the build reads each tick.
- `max-expansions` (default 50,000, 1,000 to 1,000,000): how much work one graph search may do.

## Driving
In a land vehicle from the Vehicles plugin, `/gps` and `/compass` guide you along the roads instead. This
works for the driver and for passengers, who can each have their own destination.

- The label under the arrow gives the next turn and the distance left, and the trail shows the lane to
  drive in. If you miss a turn, you get a new route within a couple of seconds.
- Chat says each turn as it comes up, one at a time (`driving.chat`). The trail changes
  colour through the next turn.
- The route ends on the street the destination's entrance opens on to. The label then says which side it is
  on, and you are left to find somewhere to stop. Getting out starts the walking trail.
- In a boat, train or aircraft you get the straight arrow.

**Autopilot.** In a vehicle that has it, the route message in chat ends in an **[Autopilot]** button. Click it, or type
`/gps auto`, and the vehicle drives itself along the route in the right-hand lane. If you are not on the route yet, it
starts once you are and you let go of the keys. W, A, S or D gives you the controls back, with a **[Resume]** button;
`/gps auto` again turns it off. The buttons need `driving.chat`. It brakes for whatever is in its lane, moves round walls and
posts, stops where the route ends, and uses fuel as you would. The trail and arrow are hidden while it drives. It works for `/compass` too. Which vehicles have it is set in the Vehicles plugin, and none do at first:

- One vehicle: `autopilot: { enabled: true }` in its file in `plugins/Vehicles/vehicles/`. A variant can have its own.
- Every land vehicle: `autopilot.all-vehicles: true` in `plugins/Vehicles/general.yml`.

`speed` beside either is the share of its top speed it drives at, 0.7 unless set. Players need `directions.command.gps.auto`, which
everyone has by default. It turns round by itself at a dead end, or if it starts facing
the wrong way. It does not give way at junctions, obey signals or overtake.

It needs:
- Vehicles 1.1.0 or newer. Without Vehicles, nothing changes.
- A road file for the world, `plugins/Directions/roads/<world>.json`. `road-network/Reveille.json` is the one
  for Reveille.
- For the best choice of street, a finished whole-world graph (see above). Without one, routes end on the
  nearest road on the map.

**Where autopilot goes wrong.** Set `driving.record-autopilot: true` and `/directions reload`. Each drive is then recorded in
`plugins/Directions/drives/`: the vehicle's place, speed and controls at every tick, but not who drove. The newest 20 are
kept. `./gradlew compareDrive` compares the newest one in `run/` with the simulator the tests use; add
`-Pdrive=<file>` for another, and `-Pshare=<speed>` if the Vehicles plugin does not have autopilots at 0.7 of top speed.

Configure it under `driving:` in `config.yml`; `enabled: false` turns it off.

**Correcting a road.** Edit `road-network/reveille-roads.json`, then run:

```
python3 road-network/scripts/plugin_roads.py road-network/reveille-roads.json road-network/Reveille.json road-network/reveille-lanes.json
```

`road-network/reveille-lanes.json` says where each way's lane runs on roads with a divider down them. To measure it again
from the world save in `run/`, run `./gradlew measureLanes` before the line above.

Copy the result into `plugins/Directions/roads/` and run `/directions reload`.

To take heights, and which roads are closed to cars, from the blocks of a world save (needs numpy):

```
python3 road-network/scripts/heights.py road-network/reveille-roads.json <world>/dimensions/minecraft/overworld/region road-network/reveille-roads.json
```

It writes nothing if any block it needs is missing from that folder.

**Known limits.** Most highway slip roads are not marked one-way yet, so a route, and
autopilot with it, could use one backwards.
Car parks and lifts are not known.

## Building
`./gradlew shadowJar`

## Testing
- ./gradlew runServer - a Paper 26.3 dev server in run/ with WorldGuard and WorldEdit.

## Troubleshooting
- If command says region not found, verify that the region exists in player's current world.
- If route quality is poor, try adjusting `transfer-penalty` and `max-walking-distance`.
- If stops advance too quickly/slowly, try adjusting `stop-arrival-buffer` and `departure-clearance-radius`.
- If stop names appear unfriendly, try adjusting `names.yml`
