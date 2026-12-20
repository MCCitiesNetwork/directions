# Directions

Paper plugin for Minecraft 26.3, Java 25. Routes by bus and train between WorldGuard regions (`/directions`), and guides
players to a region or coordinates (`/gps`, `/compass`) on foot, by road, or on autopilot. A single Gradle project. The
repository is public.

## Commands

```
./gradlew build        # tests, Checkstyle and the shaded jar in build/libs/directions-<version>.jar
./gradlew test         # about a minute; DriveAutopilotTest drives 1,200 simulated trips
./gradlew runServer    # a Paper server in run/ with WorldGuard, WorldEdit and PacketEvents
```

The version is in `gradle.properties`, every other version in `gradle/libs.versions.toml`. Shaded libraries are relocated
in `buildSrc/src/main/kotlin/directions-shared-relocation.gradle.kts`.

## Packages

Under `com.minecraftcitiesnetwork.directions`:

| Package | Holds |
|---|---|
| `command` | One `XBrigadierRegistrar` for the command tree and one `XCommand` for what it does, per root command |
| `config` | `config.yml` and `names.yml`, read with Configurate |
| `i18n` | `LangService`: `lang.yml`, with the bundled file filling the gaps |
| `graph`, `model`, `resolver` | Lines, stops, the trip search, and the stops nearest to each end |
| `navigation` | `NavigationService`: each player's trip, arrow, label and autopilot, every tick |
| `walk`, `walk.coarse` | Walking routes near the player, and over a graph of the whole world |
| `drive` | Road network, route search, guidance, autopilot |
| `walk.bukkit`, `drive.bukkit` | Their only contact with Bukkit, WorldGuard and Vehicles |

`walk` and `drive` use no Bukkit type outside their `bukkit` packages, so that their rules are tested without a server.
`CorePackagePurityTest` checks it.

## Rules

- **Vehicles is private.** The few types used from its API are written out by hand in `src/vehiclesApi`. Never copy its
  code here. Everything must still load without Vehicles, or with a version that has no autopilot.
- **Text a player reads is in `lang.yml`.** `LangKeysTest` and `DriveTextTest` fail when a key is used but missing, and
  `LangKeysTest` when one outside `driving` is there but unused. Names a player typed go through `LangService.placeholder`, never `placeholderRaw`.
- **Permissions** are checked in the registrars and declared in `paper-plugin.yml`.
- **Style** follows the Paper plugin playbook: `@NotNull` or `@Nullable` on every reference parameter and return type,
  no static or wildcard imports, `Assertions.x` in tests, accessors without `get`.
- **Directions:** x is east, z is south, right-hand traffic, speeds in the autopilot are blocks a tick.
- **Never commit** `run/`, `run-smoke/`, `sample-data/` or a world save.

Specs and plans, with the reasons behind the constants, are in `docs/superpowers/`. Update the spec with the code.

## Not as the playbook has it

Known, and left until someone decides: permission nodes are `gps.use` and not `directions.command.gps`; messages use
`LangService` and not plugin-infrastructure's `MessageContainer`; commands hold the plugin in a field; `/directions reload`
reads its files on the main thread; config files are not compared with the bundled ones for missing keys.
