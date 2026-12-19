# Autopilot Implementation Plan

**Goal:** `/gps auto` drives a land vehicle along its road route, for the vehicles a server allows.
**Spec:** `docs/superpowers/specs/2026-12-19-autopilot-design.md`

Tasks 1 and 2 are in the Vehicles repository, on `feature/vehicle-terrain`. The rest are here, on
`feature/driving-directions`. Every task is test-first and ends with the whole suite passing and a commit.

## Task 1: Settings (Vehicles)

**Files:** create `settings/AutopilotSettings`, `settings/AutopilotDefaults`; modify `GeneralSettings`,
`VehicleFile`, `VariantConfig`, `KindRegistry`, `general.yml`, `docs/configuration.md`.
**Interfaces:**

- `AutopilotSettings(boolean enabled, double speed)`; `NONE`; speed 0 means the server's.
- `AutopilotDefaults(boolean allVehicles, double speed)`; `defaults()` is off at 0.7.
- `AutopilotDefaults.allows(AutopilotSettings, VehicleTerrain)`, `AutopilotDefaults.speedFor(AutopilotSettings)`.

- [ ] Tests (`AutopilotSettingsTest`): each row of the spec's table; not on water, rail or air; a variant that
  sets only `speed` keeps its kind's `enabled`; a variant can turn its kind's off; speeds held to 0.1-1; a file
  without the section.
- [ ] Run `./gradlew :vehicles-paper:test --tests "*AutopilotSettingsTest"`: FAIL, no such classes. Implement: PASS.
- [ ] `enabled: true` on a kind that is not on land adds a problem to the load report. Test it the same way.

## Task 2: The API and the drive (Vehicles)

**Files:** create `api/Autopilot`, `api/VehicleSize`, `vehicle/AutopilotSeat`; modify `api/VehicleRef`,
`PlacedVehicle`, `DrivenVehicle`, `docs/release-notes/1.1.0.md`.
**Interfaces:** those of spec 4.1. `AutopilotSeat.take(DriveInput keys, boolean engineRunning) -> DriveInput` holds
every rule and needs no server.

- [ ] Tests (`AutopilotSeatTest`): controls become input, steer right is side negative; W, A, S and D each end it and
  are used that tick; space does not and is passed on; no engine ends it; a throw ends it with `FAILED`; NaN and
  out-of-range controls are made safe; `ended` is called once; engaging again releases the first.
- [ ] Tests (`PlacedVehicleTest`, `DrivenVehicleTest`): refused when parked or not allowed; leaving ends it.
- [ ] `DrivenVehicle.drive()` calls `take` straight after reading the driver's keys.

## Task 3: Driving

**Files:** create `drive/DriveAutopilot`, `drive/LanePath`, `drive/AutopilotControls`, `drive/AutopilotVehicle`.
**Interfaces:** `DriveAutopilot(AutopilotVehicle)`; `static refusal(route, along, at, facing) -> Refusal or null`;
`follow(route, from)`, `reroute(route, from, facing)`, `finish(Stop)`, `tick(at, facing, speed, clear) ->
AutopilotControls`, `stop()`, `done()`, `lane()`, `along()`, `sight()`.

- [ ] Test (`DriveAutopilotTest`): `SimulatedVehicle` copies Vehicles' acceleration, braking, steering ramp and
  corner braking. Drive 200 real Reveille routes at six speeds, from a tank to the fastest car, within spec section 7's
  limits. Then every refusal and every reason to stop in spec section 3 that Directions decides.
- [ ] Implement until they pass, and write the constants that did it into spec 4.2.

## Task 4: Obstacles

**Files:** create `drive/Obstacle`, `drive/LaneAhead`.
**Interfaces:** `Obstacle(Point at, double radius)`, `Obstacle.vehicle(at, facing, ahead, behind, halfWidth) ->
List<Obstacle>`; `LaneAhead.clear(lane, along, nose, reach, halfWidth, obstacles) -> double`.

- [ ] Tests (`LaneAheadTest`): in the lane, beside it, oncoming on a 6-block street, round a corner, behind, on a
  bridge above, a lorry across the road and along it.

## Task 5: In the game

**Files:** create `drive/bukkit/AutopilotBridge`, `drive/bukkit/AutopilotDriver`; modify the API stubs,
`NavigationService`, `Session`, `GpsCommand`, `GpsBrigadierRegistrar`, `paper-plugin.yml`, `lang.yml`, `README.md`.

- [ ] Extend `DriveTextTest` with a message for every refusal and every stop: FAIL, then add them.
- [ ] Test (`AutopilotRequestTest`): `AutopilotRequest.next(refusal, keys) -> Step` waits for the route and then for the
  keys to be let go, says each reason once, and refuses what waiting cannot change. FAIL, then write it.
- [ ] The **[Autopilot]** and **[Resume]** buttons, which run `/gps auto on`.
- [ ] `/gps auto`, permission `gps.autopilot` (default true), a timing line in `/directions debug walk`.
- [ ] An older Vehicles is found by looking for `engageAutopilot` before any class that uses it is loaded.
- [ ] Compare the stubs' descriptors with the built Vehicles API.
- [ ] Start a server with both jars in a directory of its own, on another port: clean start, reload and stop.
- [x] After the first drives: look at the blocks ahead and move round them (`LaneFitter`, `RoadBlocks`), take corners
  faster, hide the trail and arrow, and correct heights and closed roads in the road file (spec 4.4).
- [ ] Drive it by hand (spec section 7). A person has to; report as checked or not checked.
