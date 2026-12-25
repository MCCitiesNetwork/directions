# Directions

Paper plugin for Minecraft 26.3, Java 25. Routes by bus and train between WorldGuard regions (`/directions`), and guides
players to a region or coordinates (`/gps`, `/compass`) on foot, by road, or on autopilot. A single Gradle project. The
repository is public.

## Commands

```
./gradlew build        # tests, Checkstyle and the shaded jar in build/libs/directions-<version>.jar
./gradlew test         # about a minute; DriveAutopilotTest drives 1,200 simulated trips
./gradlew runServer    # a Paper server in run/ with WorldGuard, WorldEdit and PacketEvents
./gradlew compareDrive # how far SimulatedVehicle is from the newest autopilot drive recorded in run/
./gradlew checkRoads   # drives every lane and turn of run/Reveille with the autopilot; -Parea=x,z,r for part
./gradlew measureLanes # where each way's lane runs on Reveille's roads with a divider, from the blocks in run/
```

The version is in `gradle.properties`, every other version in `gradle/libs.versions.toml`. Shaded libraries are relocated
in `buildSrc/src/main/kotlin/directions-shared-relocation.gradle.kts`.

## Packages

Under `com.minecraftcitiesnetwork.directions`:

| Package | Holds |
|---|---|
| (root) | `DirectionsPlugin` wires everything; `DirectionsData` is what the files hold; `ExecutorState` the threads |
| `command` | One static `XCommand.create(...)` per root command; `TripReplies` says what came of a trip |
| `config` | `ConfigFiles` reads the files, `XSettings` records map them, the parsers check them |
| `i18n` | `MessageKeys`, and `Replies` for what goes into the messages |
| `graph`, `model`, `resolver` | Lines, stops, the trip search, and the stops nearest to each end |
| `navigation` | `TripService` starts trips, `TripPlanner` finds them; `NavigationService`: each player's trip, arrow, label and autopilot, every tick |
| `walk`, `walk.coarse` | Walking routes near the player, and over a graph of the whole world |
| `drive` | Road network, route search, guidance, autopilot |
| `walk.bukkit`, `drive.bukkit` | Their only contact with Bukkit, WorldGuard and Vehicles |

`walk` and `drive` use no Bukkit type outside their `bukkit` packages, so that their rules are tested without a server.
`CorePackagePurityTest` checks it.

## Rules

- **Vehicles is private.** The few types used from its API are written out by hand in `src/vehiclesApi`. Never copy its
  code here. Everything must still load without Vehicles, or with a version that has no autopilot.
- **Text anyone reads is in `messages.yml`**, with a constant in `MessageKeys`, and rendered by plugin-infrastructure's
  `MessageContainer`. `MessageKeysTest` fails when one is missing or unused. Runtime strings go in with
  `MessageContainer.value`, components with `markup`. Only `names.yml` is parsed as markup, in `DirectionsSettingsParser`.
  When a message's placeholders change, give it a new key: the operator's old line would win.
- **Permissions** are `directions.command.*`, constants on the command classes, declared in `paper-plugin.yml`.
  `PermissionsTest` compares the two.
- **What a reload replaces is read through its `AtomicReference`** each time (`DirectionsData`, `WalkSearchService`).
  Never keep a part of it in a field.
- **Files are read on `ExecutorState.files()`**, never on the main thread, other than in `onEnable`. A reload checks
  everything before it changes anything. Services take `Executor`s and do not make threads; `graphs`, `link` and `build`
  must stay single-threaded.
- **The operator's files are never written once they exist.** New settings are found with `defaults/`.
- **Style** follows the Paper plugin playbook: `@NotNull` or `@Nullable` on every reference parameter and return type,
  no static or wildcard imports, `Assertions.x` in tests, accessors without `get`.
- **Directions:** x is east, z is south, right-hand traffic, speeds in the autopilot are blocks a tick.
- **Never commit** `run/`, `run-smoke/`, `sample-data/` or a world save.

Specs and plans, with the reasons behind the constants, are in `docs/superpowers/`. Update the spec with the code.

## Not as the playbook has it

- Settings records have boxed components with defaults, not `@Required` ones: 0 and false are values an operator may
  choose, and servers with older files must still start.
- A road file with a mistake does not fail a reload; that world just has no road guidance.
- Repeating tasks use `runTaskTimer` directly, as an `Executor` cannot repeat.
- `messages.yml` gets no warning about missing keys, as the shipped text fills them.
