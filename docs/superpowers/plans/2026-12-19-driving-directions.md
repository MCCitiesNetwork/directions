# Driving Directions Implementation Plan

**Goal:** `/gps` and `/compass` guide a player in a land vehicle along Reveille's real roads, turn by turn.

**Spec:** `docs/superpowers/specs/2026-12-19-driving-directions-design.md`

**How it fits together.** `drive/` is pure Java. A `RoadNetwork` is read from a file, `RoadEnds` picks where to leave
the road, `RoadSearch` finds a `RoadRoute`, `TurnPlanner` lists its turns, and `DrivePolicy` follows it each tick.
`DriveReadout` turns the policy's state into what the label should say. `drive/bukkit/` connects that to a player.

**Code in this plan has not been compiled.** The tests decide. If a test and the code beside it disagree, check the
spec before changing the test.

## Global constraints

- Java 25, Paper 26.3, JUnit 5, Gradle. Run commands from the Directions root unless a task says otherwise.
- `drive/` outside `drive/bukkit` imports nothing from `org.bukkit`, `io.papermc`, `com.sk89q` or
  `com.minecraftcitiesnetwork.vehicles`. Task 2 adds the test.
- Coordinates: x is east, z is south. The right of a direction `(dx, dz)` is `(-dz, dx)`. Signed angles are in
  degrees and positive to the right. Traffic drives on the right.
- Lengths along roads are horizontal. `y` in road data is the road's top block, so a player's feet are at `y + 1`.
- Searches run on the main thread. Only `RoadEnds` runs on the walking pool.
- No text for players in Java: everything is in `lang.yml`. Nothing tells the player to park or names floors.
- Branches: Directions on `feature/driving-directions`, Vehicles on `feature/vehicle-terrain`. Nothing is pushed.
- Never stage `sample-data/`, `run/`, `run-smoke/` or `overworld-*.tar.gz`. Add files by name.
- Commit messages end with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.

In the paths below, `MAIN` is `src/main/java/com/minecraftcitiesnetwork/directions` and `TEST` is
`src/test/java/com/minecraftcitiesnetwork/directions`.

## Changes to the spec made while planning

Task 2 writes these into the spec.

1. **No Vehicles jar in this repo.** `MCCitiesNetwork/vehicles` is private and this repo is public, so committing
   `libs/vehicles-api.jar` would publish private code. Instead, a `vehiclesApi` source set holds hand-written
   declarations of only the types and methods `VehiclesBridge` calls. It is `compileOnly` and never reaches the jar.
2. **Rooms and streets in one chunk.** A walking-graph node covers a chunk's connected ground. A room and the street
   outside can both be nodes of one chunk at the same height, and the graph does not say which is the street. The
   street is the one that carries on along the road from chunk to chunk (Task 6).
3. **"Within 2 seconds" starts when the player leaves the route**, that is, when they are further from it than half
   the road's width plus 8 blocks. At 8 blocks a second it takes over a second just to get that far.
4. **Close already** (under 40 blocks) ends when the player is more than 200 blocks from the destination, the same
   distance as at the end of a route.
5. **"On your left"** is measured from where the player looks, so it is also right when they have stopped.
6. Height differences under 2 blocks are not shown.
7. Extra pure classes, so this logic can be tested: `Point`, `Line`, `Angles`, `DirectedRoad`, `RoadEnd`,
   `DriveReadout`, `Bearing`, `HeightHint`, `Distances`, `LandVehicles`. `TravelMode` moves from `drive/bukkit` to
   `drive`, and `DriveLabel` only fills in text.

## Review focus

1. A road that starts and ends at the same junction (5 in Reveille): driving it forwards and then straight back is
   turning round, but driving it once and leaving by the road you came in on is not. Task 5, `loopRoadTurnsACarRound`.
2. The destination is behind the player on the same one-way road, so the route uses that road twice. Task 5,
   `destinationBehindOnAOneWayRoadGoesRoundTheBlock`.
3. A room next to an alley, in the alley's chunk. Task 6, `aRoomBesideTheAlleyIsNotTheAlley`.
4. A reload while the pool is working out the ends: the old guide is dropped, so a late answer reaches nobody.
   Task 11.
5. Vehicles 1.0 installed: `terrain()` is missing, which gives one warning and no exception each tick. Task 10,
   `anOldVehiclesIsReportedOnce`.

---

## Task 1: Vehicles says what a kind travels on

Work in a worktree, because the main checkout is on another branch:

```bash
cd "/Volumes/Samsung PSSD T9 Media/GitHub/Vehicles"
git fetch origin
git worktree add -b feature/vehicle-terrain ../Vehicles-terrain origin/main
cd ../Vehicles-terrain
```

**Files** (`API` is `vehicles-api/src/main/java/com/minecraftcitiesnetwork/vehicles/api`, `PAPER` is
`vehicles-paper/src/main/java/com/minecraftcitiesnetwork/vehicles`)
- Create: `API/VehicleTerrain.java`
- Modify: `API/VehicleKind.java`, `PAPER/vehicle/movement/MovementType.java`, `PAPER/settings/VehicleDefinition.java`,
  `docs/release-notes/1.1.0.md` ("For plugin developers")
- Test: `vehicles-paper/src/test/java/com/minecraftcitiesnetwork/vehicles/vehicle/movement/MovementTypeTest.java`

**Interfaces:** `enum VehicleTerrain { LAND, WATER, AIR, RAIL }`; `@NotNull VehicleTerrain VehicleKind.terrain()`;
`VehicleTerrain MovementType.terrain()`.

- [ ] Add the failing test (imports: `VehicleTerrain`, `java.util.EnumMap`, `java.util.Map`):

```java
    /** Other plugins choose road guidance by this, so a new movement type has to pick a terrain here too. */
    @Test
    void everyMovementTypeTravelsOnItsTerrain() {
        Map<MovementType, VehicleTerrain> expected = new EnumMap<>(Map.of(
                MovementType.GROUND, VehicleTerrain.LAND,
                MovementType.HOVER, VehicleTerrain.LAND,
                MovementType.SURFACE, VehicleTerrain.WATER,
                MovementType.SUBMERSIBLE, VehicleTerrain.WATER,
                MovementType.ROTOR, VehicleTerrain.AIR,
                MovementType.FREE_FLIGHT, VehicleTerrain.AIR,
                MovementType.WINGED, VehicleTerrain.AIR,
                MovementType.FALLING, VehicleTerrain.AIR,
                MovementType.RAIL, VehicleTerrain.RAIL));
        Map<MovementType, VehicleTerrain> actual = new EnumMap<>(MovementType.class);
        for (MovementType type : MovementType.values()) {
            actual.put(type, type.terrain());
        }
        assertEquals(expected, actual);
    }
```

- [ ] Run `./gradlew :vehicles-paper:test --tests '*MovementTypeTest'`. Expect FAIL: `VehicleTerrain` does not exist.
- [ ] Implement:

```java
/** What a kind of vehicle travels on. */
public enum VehicleTerrain { LAND, WATER, AIR, RAIL }

// VehicleKind
    /** What it travels on. A hovering bike counts as land, because it drives like a ground vehicle. */
    @NotNull VehicleTerrain terrain();

// MovementType: no default branch, so a new constant does not compile until it has a terrain
    public VehicleTerrain terrain() {
        return switch (this) {
            case GROUND, HOVER -> VehicleTerrain.LAND;
            case SURFACE, SUBMERSIBLE -> VehicleTerrain.WATER;
            case ROTOR, FREE_FLIGHT, WINGED, FALLING -> VehicleTerrain.AIR;
            case RAIL -> VehicleTerrain.RAIL;
        };
    }

// VehicleDefinition
    @Override
    public VehicleTerrain terrain() {
        return this.file.movement().terrain();
    }
```

- [ ] Release note, above "No existing API signature changed.": ``- `VehicleKind.terrain()` is new: whether a kind
  travels on land, water, rails or in the air.``
- [ ] Run the test again and expect PASS. Run `./gradlew build` and expect BUILD SUCCESSFUL.
- [ ] Commit: `feat(api): say what a kind of vehicle travels on`. The jar for in-game checks is built here in Task 12.

## Task 2: Roads in memory

**Files**
- Create in `MAIN/drive/`: `Point.java`, `Angles.java`, `Line.java`, `Road.java`, `DirectedRoad.java`,
  `RoadPosition.java`, `RoadNetwork.java`
- Modify: `TEST/walk/WalkPackagePurityTest.java` (rename to `TEST/CorePackagePurityTest.java`), the spec
- Test: `TEST/drive/LineTest.java`, `TEST/drive/RoadNetworkTest.java`, helper `TEST/drive/Roads.java`

**Interfaces**

```java
public record Point(double x, double y, double z) {
    public double distanceTo(double ox, double oz);               // horizontal
}
public final class Angles {
    /** Degrees from direction a to direction b, -180 to 180, positive to the right. */
    public static double between(double ax, double az, double bx, double bz);
}
public final class Line {
    public record Near(double along, double distance, Point point) {}
    public Line(List<Point> points);                              // at least one point
    public double length();
    public Point at(double along);                                // clamped to the ends
    public Point heading(double from, double to);                 // at(to) - at(from), y 0
    public Near nearest(double x, double z, double from, double to);
    public Line part(double from, double to);
    public Line reversed();
    public static Line join(List<Line> lines);
    public List<Point> points();
}
public record Road(int id, int from, int to, boolean oneway, double width, boolean highway, boolean roundabout,
                   boolean guessed, Line line) {}
public record DirectedRoad(int index, Road road, boolean forward, int start, int end, Line line) {
    public double length();
}
public record RoadPosition(DirectedRoad road, double along, double offset, Point point) {}
public final class RoadNetwork {
    public RoadNetwork(Collection<Road> roads);
    public List<Road> roads();
    public List<DirectedRoad> directed();                         // directed().get(i).index() == i
    public List<DirectedRoad> leaving(int node);
    public @Nullable DirectedRoad reverse(DirectedRoad road);     // null on a one-way road
    public List<DirectedRoad> directions(Road road);              // one or two
    public List<RoadPosition> near(double x, double z, double radius);   // every direction, nearest first
    public @Nullable RoadPosition nearest(double x, double z);           // no radius
}
```

- [ ] Write the helper and the failing tests:

```java
/** Builds small road networks for tests. Roads are straight and 10 wide unless they say otherwise. */
public final class Roads {
    private final Map<Integer, Point> nodes = new HashMap<>();
    private final List<Road> roads = new ArrayList<>();

    public Roads node(int id, double x, double z) { return node(id, x, 64, z); }

    public Roads node(int id, double x, double y, double z) {
        nodes.put(id, new Point(x, y, z));
        return this;
    }

    public Roads road(int from, int to, String... flags) { return via(from, to, List.of(), flags); }

    /** Flags: oneway, highway, roundabout, guessed. The road's id is its place in the order added, from 0. */
    public Roads via(int from, int to, List<Point> between, String... flags) {
        List<Point> points = new ArrayList<>();
        points.add(nodes.get(from));
        points.addAll(between);
        points.add(nodes.get(to));
        Set<String> f = Set.of(flags);
        roads.add(new Road(roads.size(), from, to, f.contains("oneway"), 10, f.contains("highway"),
                f.contains("roundabout"), f.contains("guessed"), new Line(points)));
        return this;
    }

    public RoadNetwork build() { return new RoadNetwork(roads); }
}

class LineTest {
    private static final Line L = new Line(List.of(new Point(0, 64, 0), new Point(100, 64, 0), new Point(100, 74, 50)));

    @Test void lengthIsHorizontal() { assertEquals(150, L.length(), 1e-9); }

    @Test void pointAlongInterpolatesHeightAndClamps() {
        assertEquals(new Point(100, 69, 25), L.at(125));
        assertEquals(new Point(0, 64, 0), L.at(-5));
        assertEquals(new Point(100, 74, 50), L.at(999));
    }

    @Test void nearestStaysInsideTheWindow() {
        assertEquals(40, L.nearest(40, 3, 0, 150).along(), 1e-9);
        assertEquals(3, L.nearest(40, 3, 0, 150).distance(), 1e-9);
        assertEquals(60, L.nearest(40, 3, 60, 150).along(), 1e-9);
    }

    @Test void reversedRunsTheOtherWay() { assertEquals(L.at(30), L.reversed().at(120)); }

    @Test void partKeepsTheCorner() {
        Line part = L.part(90, 110);
        assertEquals(20, part.length(), 1e-9);
        assertEquals(new Point(100, 64, 0), part.at(10));
    }

    @Test void aRightTurnIsPositive() {
        assertEquals(90, Angles.between(1, 0, 0, 1), 1e-9);   // east, then south
        assertEquals(-90, Angles.between(1, 0, 0, -1), 1e-9);
    }
}

class RoadNetworkTest {
    private final RoadNetwork net = new Roads().node(1, 0, 0).node(2, 100, 0).node(3, 100, 100)
            .road(1, 2).road(2, 3, "oneway").build();

    @Test void aOneWayRoadLeavesOnlyItsStart() {
        assertEquals(2, net.leaving(2).size());               // back to 1, on to 3
        assertTrue(net.leaving(3).isEmpty());
        assertNull(net.reverse(net.directions(net.roads().get(1)).getFirst()));
    }

    @Test void reversingTwiceGivesTheSameRoad() {
        DirectedRoad there = net.leaving(1).getFirst();
        assertSame(there, net.reverse(net.reverse(there)));
    }

    @Test void nearGivesEachDirectionItsOwnDistanceAlong() {
        List<RoadPosition> near = net.near(30, 4, 24);
        assertEquals(2, near.size());
        assertEquals(Set.of(30.0, 70.0), near.stream().map(RoadPosition::along).collect(Collectors.toSet()));
        assertEquals(4, near.getFirst().offset(), 1e-9);
    }

    @Test void nearestHasNoLimit() { assertEquals(1, net.nearest(100, 900).road().road().id()); }

    @Test void aLoopRoadLeavesItsJunctionBothWays() {
        RoadNetwork loop = new Roads().node(1, 0, 0)
                .via(1, 1, List.of(new Point(50, 64, 0), new Point(50, 64, 50))).build();
        assertEquals(2, loop.leaving(1).size());
    }
}
```

- [ ] In the purity test, check both `walk` and `drive`, skip each one's `bukkit` folder, and add
  `import com.minecraftcitiesnetwork.vehicles` to the forbidden imports.
- [ ] Run `./gradlew test --tests '*LineTest' --tests '*RoadNetworkTest' --tests '*CorePackagePurityTest'`. Expect
  FAIL: the classes do not exist.
- [ ] Implement. `Angles.between` is `toDegrees(atan2(ax * bz - az * bx, ax * bx + az * bz))`. `Line` keeps the
  distance to each point in an array, treats a piece of no length as a point, and interpolates `y`. `RoadNetwork`
  gives road `i` the directed indexes in order, with a reverse-index array (-1 for one-way). `near` and `nearest`
  check each road's bounding box first, then call `line.nearest`.
- [ ] Run the same command and expect PASS. Run `./gradlew build`.
- [ ] Write the "Changes to the spec" above into spec sections 1, 3.1, 5.1, 6.4 and 7, and set its status to
  "approved, 2026-12-19".
- [ ] Commit: `Hold a road network in memory`

## Task 3: The road file

**Files**
- Create: `road-network/scripts/plugin_roads.py`, `road-network/Reveille.json` (generated, about 340 KB),
  `MAIN/drive/RoadNetworkReader.java`
- Test: `TEST/drive/RoadNetworkReaderTest.java`

**Interfaces:** `static RoadNetwork RoadNetworkReader.read(Reader json) throws RoadFileException`.
`RoadFileException extends Exception` is nested in the reader. Its message names the road and the reason.

- [ ] Write the failing tests:

```java
class RoadNetworkReaderTest {
    private static final String NODES = "\"nodes\":[[1,0,64,0],[2,100,64,0]]";
    private static final String ROAD = """
            {"id":7,"from":1,"to":2,"oneway":true,"width":8,"kind":"highway","roundabout":false,"guessed":true,
             "points":[[0,64,0],[100,64,0]],"name":"ignored"}""";

    private static RoadNetwork read(String json) throws RoadNetworkReader.RoadFileException {
        return RoadNetworkReader.read(new StringReader(json));
    }

    private static String file(String road) { return "{\"version\":1," + NODES + ",\"roads\":[" + road + "]}"; }

    private static void rejects(String json, String reason) {
        var e = assertThrows(RoadNetworkReader.RoadFileException.class, () -> read(json));
        assertTrue(e.getMessage().contains(reason), e.getMessage());
    }

    @Test void readsEveryFieldAndIgnoresUnknownOnes() throws Exception {
        Road road = read(file(ROAD)).roads().getFirst();
        assertEquals(7, road.id());
        assertTrue(road.oneway() && road.highway() && road.guessed());
        assertEquals(8, road.width());
        assertEquals(100, road.line().length(), 1e-9);
    }

    @Test void unmeasuredWidthReadsAsSix() throws Exception {
        assertEquals(6, read(file(ROAD.replace("\"width\":8", "\"width\":0"))).roads().getFirst().width());
    }

    @Test void unknownVersion() { rejects(file(ROAD).replace("\"version\":1", "\"version\":2"), "version 2"); }
    @Test void unknownNode() { rejects(file(ROAD.replace("\"to\":2", "\"to\":9")), "road 7: no node 9"); }
    @Test void onePoint() { rejects(file(ROAD.replace(",[100,64,0]]", "]")), "road 7: fewer than two points"); }
    @Test void missingNumber() { rejects(file(ROAD.replace("\"width\":8,", "")), "road 7: no width"); }
    @Test void notFinite() { rejects(file(ROAD.replace("[100,64,0]", "[1e999,64,0]")), "road 7: bad point"); }
    @Test void shortPoint() { rejects(file(ROAD.replace("[100,64,0]", "[100,64]")), "road 7: bad point"); }
    @Test void unknownKind() { rejects(file(ROAD.replace("highway", "canal")), "road 7: unknown kind canal"); }
    @Test void truncated() { rejects(file(ROAD).substring(0, 60), "not valid JSON"); }
    @Test void empty() { rejects("", "not valid JSON"); }

    @Test void reveilleLoads() throws Exception {
        try (Reader in = Files.newBufferedReader(Path.of("road-network/Reveille.json"))) {
            assertEquals(1390, RoadNetworkReader.read(in).roads().size());
        }
    }
}
```

- [ ] Run `./gradlew test --tests '*RoadNetworkReaderTest'`. Expect FAIL: no such class.
- [ ] Implement the reader with Gson's `JsonParser`. Read each value through helpers that throw
  `RoadFileException("road 7: no width")` when it is missing, the wrong type or not finite. Wrap
  `JsonParseException`, and a result that is not an object, as "not valid JSON".
- [ ] Write the converter (run against the real data while planning):

```python
"""reveille-roads.json -> the road file the Directions plugin reads.

usage: python3 -I plugin_roads.py <reveille-roads.json> <out.json>
"""
import json
import sys


def convert(data):
    edges = [e for e in data["edges"] if e["kind"] in ("road", "highway")]
    used = {e["from"] for e in edges} | {e["to"] for e in edges}
    return {
        "version": 1,
        "nodes": [[n["id"], n["x"], n["y"], n["z"]] for n in data["nodes"] if n["id"] in used],
        "roads": [{
            "id": e["id"], "from": e["from"], "to": e["to"], "oneway": bool(e["oneway"]),
            "width": e.get("width") or 0, "kind": e["kind"],
            "roundabout": bool(e.get("roundabout")),
            "guessed": bool(e.get("inferred")) and not e.get("proven"),
            "points": e["points"],
        } for e in edges],
    }


if __name__ == "__main__":
    with open(sys.argv[1]) as f:
        result = convert(json.load(f))
    with open(sys.argv[2], "w") as f:
        json.dump(result, f, separators=(",", ":"))
    print(len(result["nodes"]), "nodes,", len(result["roads"]), "roads,",
          sum(r["guessed"] for r in result["roads"]), "guessed")
```

- [ ] Run `python3 -I road-network/scripts/plugin_roads.py road-network/reveille-roads.json road-network/Reveille.json`.
  Expect `944 nodes, 1390 roads, 17 guessed`.
- [ ] Run the tests again and expect PASS. Run `./gradlew build`.
- [ ] Commit: `Read a world's roads from a file`

## Task 4: A route and its turns

**Files**
- Create in `MAIN/drive/`: `RoadRoute.java`, `TurnKind.java`, `Turn.java`, `TurnPlanner.java`
- Test: `TEST/drive/RoadRouteTest.java`, `TEST/drive/TurnPlannerTest.java`

**Interfaces**

```java
public enum TurnKind { KEEP_LEFT, KEEP_RIGHT, BEAR_LEFT, BEAR_RIGHT, TURN_LEFT, TURN_RIGHT, U_TURN, ROUNDABOUT;
    public String key();                                          // "keep-left", for lang.yml
}
/** An instruction: where its first junction is, where its last one is, and the exit (0 if not a roundabout). */
public record Turn(double at, double until, TurnKind kind, int exit) {}

public final class RoadRoute {
    /** One road of the route, and where on the route it starts and ends. */
    public record Stretch(DirectedRoad road, double from, double to) {}
    public RoadRoute(RoadNetwork network, List<DirectedRoad> roads, double startAlong, double endAlong, double walk);
    public List<Stretch> stretches();
    public Line line();
    public double length();
    public double walk();                                         // on foot, after the road
    public double remaining(double along);                        // by road only
    public Line.Near nearest(double along, double x, double z);   // 16 behind to 96 ahead
    public double widthAt(double along);
    public Point lanePoint(double along);
    public List<Turn> turns();
    public @Nullable Turn nextTurn(double along);                 // first with until > along
}
final class TurnPlanner { static List<Turn> plan(RoadNetwork network, List<RoadRoute.Stretch> stretches, Line line); }
```

- [ ] Write the failing tests:

```java
class RoadRouteTest {
    /** Out along z=0, round the end and back along z=20: it passes 20 blocks from itself. */
    private final RoadNetwork net = new Roads().node(1, 0, 0).node(2, 300, 0).node(3, 300, 20).node(4, 0, 20)
            .road(1, 2).road(2, 3).road(3, 4, "oneway").build();
    private final RoadRoute route = new RoadRoute(net, List.of(
            net.leaving(1).getFirst(), to(net, 2, 3), to(net, 3, 4)), 50, 250, 30);

    static DirectedRoad to(RoadNetwork net, int from, int to) {
        return net.leaving(from).stream().filter(r -> r.end() == to).findFirst().orElseThrow();
    }

    @Test void startsAndEndsPartWayAlongRoads() {
        assertEquals(250 + 20 + 250, route.length(), 1e-9);
        assertEquals(new Point(50, 64, 0), route.line().at(0));
        assertEquals(new Point(50, 64, 20), route.line().at(route.length()));
        assertEquals(route.length() - 100, route.remaining(100), 1e-9);
    }

    @Test void doesNotJumpToALaterPartOfTheRouteNearby() {
        // Nearer to the way back (z=20), but the player is on the way out.
        assertEquals(50, route.nearest(48, 100, 12).along(), 1e-9);
    }

    @Test void twoWayRoadsUseTheRightHandLane() {
        assertEquals(new Point(60, 64, 2.5), route.lanePoint(10));      // eastbound: right is south
    }

    @Test void oneWayRoadsUseTheCentre() { assertEquals(20, route.lanePoint(400).z(), 1e-9); }

    @Test void theLaneIsNeverMoreThanFourFromTheCentre() {
        Road wide = new Road(0, 1, 2, false, 40, false, false, false,
                new Line(List.of(new Point(0, 64, 0), new Point(100, 64, 0))));
        RoadNetwork n = new RoadNetwork(List.of(wide));
        assertEquals(4, new RoadRoute(n, List.of(n.leaving(1).getFirst()), 0, 100, 0).lanePoint(50).z(), 1e-9);
    }
}

class TurnPlannerTest {
    /** Arrives eastwards at (100, 0), then leaves at {@code degrees} to the right of ahead. */
    private static List<Turn> junction(double degrees, double... others) {
        Roads roads = new Roads().node(1, 0, 0).node(2, 100, 0);
        roads.node(3, 100 + 100 * Math.cos(Math.toRadians(degrees)), 100 * Math.sin(Math.toRadians(degrees)));
        roads.road(1, 2).road(2, 3);
        for (int i = 0; i < others.length; i++) {
            roads.node(10 + i, 100 + 100 * Math.cos(Math.toRadians(others[i])), 100 * Math.sin(Math.toRadians(others[i])));
            roads.road(2, 10 + i);
        }
        return turns(roads.build(), 1, 2, 3);
    }

    private static List<Turn> turns(RoadNetwork net, int... nodes) {
        List<DirectedRoad> path = new ArrayList<>();
        for (int i = 1; i < nodes.length; i++) {
            path.add(RoadRouteTest.to(net, nodes[i - 1], nodes[i]));
        }
        return new RoadRoute(net, path, 0, path.getLast().length(), 0).turns();
    }

    @ParameterizedTest
    @CsvSource({"90, TURN_RIGHT", "-90, TURN_LEFT", "61, TURN_RIGHT", "149, TURN_RIGHT", "45, BEAR_RIGHT",
            "-45, BEAR_LEFT", "26, BEAR_RIGHT", "160, U_TURN", "-170, U_TURN"})
    void theAngleChoosesTheInstruction(double degrees, TurnKind kind) {
        assertEquals(List.of(new Turn(100, 100, kind, 0)), junction(degrees, -120));
    }

    @Test void straightOnSaysNothing() { assertEquals(List.of(), junction(0, 90, -90)); }

    @Test void aForkSaysWhichSideToKeep() {
        assertEquals(TurnKind.KEEP_LEFT, junction(-10, 20).getFirst().kind());
        assertEquals(TurnKind.KEEP_RIGHT, junction(10, -20).getFirst().kind());
    }

    @Test void aBendWithNoOtherRoadSaysNothing() { assertEquals(List.of(), junction(90)); }

    @Test void turningBackAtADeadEndIsAUTurn() {
        RoadNetwork net = new Roads().node(1, 0, 0).node(2, 100, 0).road(1, 2).build();
        assertEquals(TurnKind.U_TURN, turns(net, 1, 2, 1).getFirst().kind());
    }

    @Test void anOffsetCrossingIsOneStraightMove() {
        // East to (100,0), 10 south to (100,10), east again, with a side road at each junction.
        RoadNetwork net = new Roads().node(1, 0, 0).node(2, 100, 0).node(3, 100, 10).node(4, 200, 10)
                .node(5, 100, -100).node(6, 100, 110).road(1, 2).road(2, 3).road(3, 4).road(2, 5).road(3, 6).build();
        assertEquals(List.of(), turns(net, 1, 2, 3, 4));
        assertEquals(List.of(new Turn(100, 110, TurnKind.TURN_RIGHT, 0)), turns(net, 1, 2, 3, 6));
    }

    /** Anticlockwise ring of radius 20 round (0,0). In from the west; exits are counted from there. */
    private static RoadNetwork roundabout(String southFlag) {
        Roads r = new Roads().node(1, -120, 0).node(2, -20, 0).node(3, 0, 20).node(4, 20, 0).node(5, 0, -20)
                .node(13, 0, 120).node(14, 120, 0).node(15, 0, -120)
                .road(1, 2).road(2, 3, "oneway", "roundabout").road(3, 4, "oneway", "roundabout")
                .road(4, 5, "oneway", "roundabout").road(5, 2, "oneway", "roundabout").road(4, 14).road(5, 15);
        if (southFlag.equals("arriveOnly")) r.road(13, 3, "oneway"); else r.road(3, 13);
        return r.build();
    }

    @Test void exitsAreCountedFromWhereYouEnter() {
        RoadNetwork net = roundabout("twoWay");
        assertEquals(1, turns(net, 1, 2, 3, 13).getFirst().exit());
        List<Turn> second = turns(net, 1, 2, 3, 4, 14);
        assertEquals(1, second.size());
        assertEquals(TurnKind.ROUNDABOUT, second.getFirst().kind());
        assertEquals(2, second.getFirst().exit());
        assertEquals(100, second.getFirst().at(), 1e-9);
    }

    @Test void aRoadYouCanOnlyArriveByIsNotAnExit() {
        assertEquals(1, turns(roundabout("arriveOnly"), 1, 2, 3, 4, 14).getFirst().exit());
    }

    @Test void goingAllTheWayRoundLeavesByTheLastExit() {
        assertEquals(4, turns(roundabout("twoWay"), 1, 2, 3, 4, 5, 2, 1).getFirst().exit());
    }
}
```

- [ ] Run `./gradlew test --tests '*RoadRouteTest' --tests '*TurnPlannerTest'`. Expect FAIL: no such classes.
- [ ] Implement `RoadRoute`. Join each road's `line().part(...)`. `lanePoint` moves `line.at(along)` by
  `min(4, width / 4)` to the right of `line.heading(along - 1, along + 1)`, unless the road is one-way.
- [ ] Implement `TurnPlanner`:

```java
final class TurnPlanner {
    private static final double MEASURE = 12;
    private static final double MERGE = 15;
    private static final double STRAIGHT = 25;
    private static final double BEAR = 60;
    private static final double TURN = 150;
    private static final double FORK = 35;

    private final RoadNetwork network;
    private final List<RoadRoute.Stretch> stretches;
    private final Line line;
    private final List<Turn> turns = new ArrayList<>();

    static List<Turn> plan(RoadNetwork network, List<RoadRoute.Stretch> stretches, Line line) {
        TurnPlanner planner = new TurnPlanner(network, stretches, line);
        planner.run();
        return List.copyOf(planner.turns);
    }

    /** Junction i joins stretch i to stretch i + 1. */
    private void run() {
        int last = stretches.size() - 2;
        int i = 0;
        if (roundabout(0)) {
            i = leaveRoundabout(0, 0);
        }
        while (i <= last) {
            if (roundabout(i + 1)) {
                i = leaveRoundabout(stretches.get(i).to(), i + 1);
            } else if (turnsBack(i)) {
                turns.add(new Turn(stretches.get(i).to(), stretches.get(i).to(), TurnKind.U_TURN, 0));
                i++;
            } else if (otherWays(i).isEmpty()) {
                i++;
            } else {
                int end = i;
                while (end < last && !roundabout(end + 2) && !turnsBack(end + 1) && !otherWays(end + 1).isEmpty()
                        && stretches.get(end + 1).to() - stretches.get(end).to() < MERGE) {
                    end++;
                }
                addTurn(i, end);
                i = end + 1;
            }
        }
    }

    /** Adds "take exit N" for the ring whose first stretch is {@code first}; returns the next junction to look at. */
    private int leaveRoundabout(double at, int first) {
        int exits = 0;
        for (int i = first; i < stretches.size() - 1; i++) {
            DirectedRoad next = stretches.get(i + 1).road();
            DirectedRoad arrived = stretches.get(i).road();
            Point in = arrived.line().heading(arrived.length() - MEASURE, arrived.length());
            List<DirectedRoad> leaving = network.leaving(arrived.end()).stream()
                    .filter(r -> !r.road().roundabout())
                    .sorted(Comparator.comparingDouble(r -> -angle(in, r.line().heading(0, MEASURE))))
                    .toList();
            if (!next.road().roundabout()) {
                turns.add(new Turn(at, stretches.get(i).to(), TurnKind.ROUNDABOUT, exits + leaving.indexOf(next) + 1));
                return i + 1;
            }
            exits += leaving.size();
        }
        return stretches.size();                                  // the route ends on the roundabout
    }

    private void addTurn(int first, int last) {
        double at = stretches.get(first).to();
        double until = stretches.get(last).to();
        Point in = line.heading(at - MEASURE, at);
        double angle = angle(in, line.heading(until, until + MEASURE));
        TurnKind kind = kind(angle);
        if (kind == null) {
            double nearest = Double.NaN;
            for (int i = first; i <= last; i++) {
                for (DirectedRoad other : otherWays(i)) {
                    double a = angle(in, other.line().heading(0, MEASURE));
                    if (Math.abs(a) <= FORK && !(Math.abs(a - angle) >= Math.abs(nearest - angle))) {
                        nearest = a;
                    }
                }
            }
            if (Double.isNaN(nearest)) {
                return;
            }
            kind = angle < nearest ? TurnKind.KEEP_LEFT : TurnKind.KEEP_RIGHT;
        }
        turns.add(new Turn(at, until, kind, 0));
    }

    private static @Nullable TurnKind kind(double angle) {
        double size = Math.abs(angle);
        boolean right = angle > 0;
        if (size > TURN) return TurnKind.U_TURN;
        if (size >= BEAR) return right ? TurnKind.TURN_RIGHT : TurnKind.TURN_LEFT;
        if (size >= STRAIGHT) return right ? TurnKind.BEAR_RIGHT : TurnKind.BEAR_LEFT;
        return null;
    }

    private List<DirectedRoad> otherWays(int junction) {
        DirectedRoad arrived = stretches.get(junction).road();
        DirectedRoad next = stretches.get(junction + 1).road();
        return network.leaving(arrived.end()).stream()
                .filter(r -> r != next && r != network.reverse(arrived)).toList();
    }

    private boolean turnsBack(int junction) {
        return stretches.get(junction + 1).road() == network.reverse(stretches.get(junction).road());
    }

    private boolean roundabout(int stretch) { return stretches.get(stretch).road().road().roundabout(); }

    private static double angle(Point a, Point b) { return Angles.between(a.x(), a.z(), b.x(), b.z()); }
}
```

- [ ] Run the same command and expect PASS. Run `./gradlew build`.
- [ ] Commit: `Work out the turns of a road route`

## Task 5: Finding the route

**Files**
- Create in `MAIN/drive/`: `RoadEnd.java`, `RoadSearch.java`
- Test: `TEST/drive/RoadSearchTest.java`, `TEST/drive/ReveilleRoadsTest.java`

**Interfaces**

```java
/** A place to leave the road, and the walk from there. {@code along} runs in the road's own direction. */
public record RoadEnd(Road road, double along, double walk) {}
public final class RoadSearch {
    public record Found(RoadRoute route, double cost) {}
    /** Places to start from. {@code heading} is null when the player is not moving. */
    public static List<RoadPosition> starts(RoadNetwork network, Point player, @Nullable Point heading);
    public static @Nullable Found find(RoadNetwork network, List<RoadPosition> starts, List<RoadEnd> ends);
}
```

- [ ] Write the failing tests:

```java
class RoadSearchTest {
    private static RoadEnd end(RoadNetwork net, int road, double along) {
        return new RoadEnd(net.roads().get(road), along, 0);
    }

    private static List<Integer> ids(RoadSearch.Found found) {
        return found.route().stretches().stream().map(s -> s.road().road().id()).toList();
    }

    /** Starts here are at least 24 blocks from a corner; nearer, the next road is a fair place to start too. */
    private static RoadSearch.Found from(RoadNetwork net, Point at, Point heading, RoadEnd end) {
        return RoadSearch.find(net, RoadSearch.starts(net, at, heading), List.of(end));
    }

    /** A 100-block square: 1 top left, 2 top right, 3 bottom right, 4 bottom left. Roads 0 to 3 run clockwise. */
    private static Roads square(String... flags) {
        return new Roads().node(1, 0, 0).node(2, 100, 0).node(3, 100, 100).node(4, 0, 100)
                .road(1, 2, flags).road(2, 3, flags).road(3, 4, flags).road(4, 1, flags);
    }

    @Test void destinationBehindOnAOneWayRoadGoesRoundTheBlock() {
        RoadNetwork net = square("oneway").build();
        assertEquals(List.of(0, 1, 2, 3, 0), ids(from(net, new Point(60, 65, 0), null, end(net, 0, 20))));
    }

    @Test void destinationAheadOnTheSameRoadIsDirect() {
        RoadNetwork net = square().build();
        assertEquals(60, from(net, new Point(20, 65, 0), null, end(net, 0, 80)).route().length(), 1e-9);
    }

    @Test void neverTurnsBackExceptAtADeadEnd() {
        // Heading east on road 0 with the destination behind: round the square, not a U-turn at node 2.
        RoadNetwork net = square().build();
        assertEquals(List.of(0, 1, 2, 3, 0), ids(from(net, new Point(60, 65, 0), new Point(1, 0, 0), end(net, 0, 20))));
        RoadNetwork street = new Roads().node(1, 0, 0).node(2, 100, 0).road(1, 2).build();
        RoadSearch.Found back = from(street, new Point(80, 65, 0), new Point(1, 0, 0), end(street, 0, 20));
        assertEquals(List.of(0, 0), ids(back));
        assertEquals(20 + 60 + 80, back.cost(), 1e-9);
    }

    @Test void loopRoadTurnsACarRound() {
        RoadNetwork net = new Roads().node(1, 0, 0).node(2, 100, 0).road(1, 2)
                .via(2, 2, List.of(new Point(130, 64, -20), new Point(130, 64, 20))).build();
        assertEquals(List.of(0, 1, 0), ids(from(net, new Point(60, 65, 0), new Point(1, 0, 0), end(net, 0, 20))));
    }

    @Test void fewerTurnsWinWhenLengthsAreClose() {
        // From 2 to 3: 110 blocks round three sides of a box, or 117 along a gentle curve.
        RoadNetwork net = new Roads().node(1, 0, 0).node(2, 100, 0).node(3, 200, 0).node(4, 300, 0)
                .node(5, 100, 5).node(6, 200, 5)
                .road(1, 2).via(2, 3, List.of(new Point(150, 64, -30))).road(2, 5).road(5, 6).road(6, 3).road(3, 4).build();
        assertEquals(List.of(0, 1, 5), ids(from(net, new Point(50, 65, 0), new Point(1, 0, 0), end(net, 5, 50))));
    }

    @Test void aConfirmedRoadBeatsAGuessedOne() {
        RoadNetwork net = new Roads().node(1, 0, 0).node(2, 100, 0).node(3, 200, 0).node(4, 300, 0)
                .road(1, 2).road(2, 3, "guessed").via(2, 3, List.of(new Point(150, 64, 40))).road(3, 4).build();
        assertEquals(List.of(0, 2, 3), ids(from(net, new Point(10, 65, 0), null, end(net, 3, 50))));
    }

    @Test void heightTellsTheBridgeFromTheRoadUnderIt() {
        RoadNetwork net = new Roads().node(1, -100, 64, 0).node(2, 100, 64, 0)
                .node(3, 0, 76, -100).node(4, 0, 76, 100).road(1, 2).road(3, 4).build();
        assertEquals(Set.of(0), roads(RoadSearch.starts(net, new Point(2, 65, 2), null)));
        assertEquals(Set.of(1), roads(RoadSearch.starts(net, new Point(2, 77, 2), null)));
    }

    @Test void aMovingPlayerKeepsTheirDirection() {
        RoadNetwork net = new Roads().node(1, 0, 0).node(2, 100, 0).road(1, 2).build();
        List<RoadPosition> west = RoadSearch.starts(net, new Point(50, 65, 2), new Point(-3, 0, 0));
        assertEquals(1, west.size());
        assertFalse(west.getFirst().road().forward());
        RoadNetwork oneway = new Roads().node(1, 0, 0).node(2, 100, 0).road(1, 2, "oneway").build();
        assertEquals(1, RoadSearch.starts(oneway, new Point(50, 65, 2), new Point(-3, 0, 0)).size());
    }

    @Test void tooFarFromAnyRoadHasNoStart() {
        assertTrue(RoadSearch.starts(square().build(), new Point(50, 65, -25), null).isEmpty());
    }

    @Test void noWayThereIsNull() {
        RoadNetwork net = new Roads().node(1, 0, 0).node(2, 100, 0).node(3, 500, 0).node(4, 600, 0)
                .road(1, 2).road(3, 4).build();
        assertNull(from(net, new Point(50, 65, 0), null, end(net, 1, 50)));
    }

    @Test void aShorterWalkCanWinOverAShorterDrive() {
        RoadNetwork net = square().build();
        List<RoadPosition> start = RoadSearch.starts(net, new Point(0, 65, 50), null);
        RoadEnd far = new RoadEnd(net.roads().get(0), 60, 5);
        RoadEnd near = new RoadEnd(net.roads().get(0), 40, 30);
        assertEquals(5, RoadSearch.find(net, start, List.of(near, far)).route().walk());
    }

    /** Compares the cost with trying every way there, in the same terms: directed roads, no turning back. */
    @Test void matchesTryingEveryWay() {
        Random random = new Random(42);
        int found = 0;
        for (int run = 0; run < 300; run++) {
            Roads roads = new Roads();
            for (int n = 0; n < 5; n++) roads.node(n, random.nextInt(200), random.nextInt(200));
            for (int r = 0; r < 7; r++) {
                int a = random.nextInt(5);
                int b = (a + 1 + random.nextInt(4)) % 5;
                roads.road(a, b, random.nextInt(3) == 0 ? "oneway" : random.nextInt(3) == 0 ? "guessed" : "plain");
            }
            RoadNetwork net = roads.build();
            DirectedRoad first = net.directed().get(random.nextInt(net.directed().size()));
            double along = first.length() * random.nextDouble();
            RoadPosition start = new RoadPosition(first, along, 3, first.line().at(along));
            Road target = net.roads().get(random.nextInt(7));
            RoadEnd end = new RoadEnd(target, target.line().length() * random.nextDouble(), 4);
            double expected = new EveryWay(net, end).best(start);
            RoadSearch.Found actual = RoadSearch.find(net, List.of(start), List.of(end));
            if (Double.isInfinite(expected)) {
                assertNull(actual, "run " + run);
            } else {
                found++;
                assertEquals(expected, actual.cost(), 1e-6, "run " + run);
            }
        }
        assertTrue(found > 150, "only " + found + " networks had a route");
    }

    private static final class EveryWay {
        private final RoadNetwork net;
        private final RoadEnd end;
        private double best = Double.POSITIVE_INFINITY;

        EveryWay(RoadNetwork net, RoadEnd end) { this.net = net; this.end = end; }

        double best(RoadPosition start) {
            DirectedRoad r = start.road();
            double target = endOn(r);
            if (target >= start.along()) best = start.offset() + (target - start.along()) * rate(r) + 2 * end.walk();
            go(r, start.offset() + (r.length() - start.along()) * rate(r), new HashSet<>(Set.of(r.index())));
            return best;
        }

        private void go(DirectedRoad at, double cost, Set<Integer> used) {
            List<DirectedRoad> ways = net.leaving(at.end());
            for (DirectedRoad next : ways) {
                boolean back = next == net.reverse(at);
                if (back && ways.size() > 1) continue;
                Point in = at.line().heading(at.length() - 12, at.length());
                Point out = next.line().heading(0, 12);
                boolean sharp = Math.abs(Angles.between(in.x(), in.z(), out.x(), out.z())) >= 60;
                double c = cost + (back ? 60 : sharp ? 15 : 0);
                if (c >= best) continue;
                double target = endOn(next);
                if (target >= 0) best = Math.min(best, c + target * rate(next) + 2 * end.walk());
                if (used.add(next.index())) {
                    go(next, c + next.length() * rate(next), used);
                    used.remove(next.index());
                }
            }
        }

        private double endOn(DirectedRoad r) {
            return r.road() != end.road() ? -1 : r.forward() ? end.along() : r.length() - end.along();
        }

        private static double rate(DirectedRoad r) { return r.road().guessed() ? 1.5 : 1; }
    }

    private static Set<Integer> roads(List<RoadPosition> positions) {
        return positions.stream().map(p -> p.road().road().id()).collect(Collectors.toSet());
    }
}

/** Checks on the road data itself, with routes between 200 pairs of junctions. */
class ReveilleRoadsTest {
    private static RoadNetwork net;

    @BeforeAll static void load() throws Exception {
        try (Reader in = Files.newBufferedReader(Path.of("road-network/Reveille.json"))) {
            net = RoadNetworkReader.read(in);
        }
    }

    private record Trip(RoadPosition start, RoadEnd end) {}

    private static List<Trip> trips() {
        Random random = new Random(7);
        List<Trip> trips = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            DirectedRoad from = net.directed().get(random.nextInt(net.directed().size()));
            Road to = net.roads().get(random.nextInt(net.roads().size()));
            trips.add(new Trip(new RoadPosition(from, 0, 0, from.line().at(0)), new RoadEnd(to, to.line().length() / 2, 0)));
        }
        return trips;
    }

    @Test void thereIsARouteWhereverTheOneWayStreetsAllowOne() {
        int routes = 0;
        for (Trip trip : trips()) {
            RoadSearch.Found found = RoadSearch.find(net, List.of(trip.start()), List.of(trip.end()));
            boolean reachable = reachable(trip.start().road()).stream().anyMatch(r -> r.road() == trip.end().road());
            assertEquals(reachable, found != null, () -> "road " + trip.start().road().road().id() + " to " + trip.end().road().id());
            if (found == null) continue;
            routes++;
            DirectedRoad previous = null;
            for (RoadRoute.Stretch stretch : found.route().stretches()) {
                assertTrue(stretch.road().forward() || !stretch.road().road().oneway());
                if (previous != null) assertEquals(previous.end(), stretch.road().start());
                previous = stretch.road();
            }
        }
        assertTrue(routes >= 190, "only " + routes + " of 200 trips have a route");
    }

    /** Follows every road leaving each junction, and turns back only at a dead end, as the search does. */
    private static Set<DirectedRoad> reachable(DirectedRoad start) {
        Set<DirectedRoad> seen = new HashSet<>(Set.of(start));
        Deque<DirectedRoad> queue = new ArrayDeque<>(seen);
        while (!queue.isEmpty()) {
            DirectedRoad at = queue.poll();
            List<DirectedRoad> ways = net.leaving(at.end());
            for (DirectedRoad next : ways) {
                if ((ways.size() == 1 || next != net.reverse(at)) && seen.add(next)) queue.add(next);
            }
        }
        return seen;
    }

    @Test void eachSearchTakesUnderFiveMilliseconds() {
        List<Trip> trips = trips();
        for (int warmUp = 0; warmUp < 5; warmUp++) trips.forEach(ReveilleRoadsTest::time);
        for (Trip trip : trips) {
            // The middle of three, so that one pause of the JVM does not fail the build.
            long[] nanos = {time(trip), time(trip), time(trip)};
            Arrays.sort(nanos);
            assertTrue(nanos[1] < 5_000_000, "took " + nanos[1] / 1e6 + " ms");
        }
    }

    private static long time(Trip trip) {
        long start = System.nanoTime();
        RoadSearch.find(net, List.of(trip.start()), List.of(trip.end()));
        return System.nanoTime() - start;
    }
}
```

- [ ] Run `./gradlew test --tests '*RoadSearchTest' --tests '*ReveilleRoadsTest'`. Expect FAIL: no such classes.
- [ ] Implement `starts`: `network.near(x, z, 24)`, keep those whose `point().y()` is within 5 of the player's `y`,
  then keep those whose direction at `along` is within 90° of `heading`, unless that leaves none.
- [ ] Implement `find`. A state is "at the end of directed road i":

```java
    public static @Nullable Found find(RoadNetwork network, List<RoadPosition> starts, List<RoadEnd> ends) {
        int n = network.directed().size();
        double[] cost = new double[n];
        Arrays.fill(cost, Double.POSITIVE_INFINITY);
        int[] parent = new int[n];
        RoadPosition[] startOf = new RoadPosition[n];
        Map<Integer, List<RoadEnd>> endsByRoad = ends.stream().collect(Collectors.groupingBy(e -> e.road().id()));
        PriorityQueue<Entry> open = new PriorityQueue<>(
                Comparator.comparingDouble(Entry::cost).thenComparingInt(Entry::road));
        Best best = null;

        for (RoadPosition start : starts) {
            DirectedRoad road = start.road();
            for (RoadEnd end : endsByRoad.getOrDefault(road.road().id(), List.of())) {
                double driven = alongIn(road, end) - start.along();
                if (driven >= 0) {
                    best = better(best, new Best(start.offset() + driven * rate(road) + WALK_COST * end.walk(),
                            road, -1, start, end));
                }
            }
            double g = start.offset() + (road.length() - start.along()) * rate(road);
            if (g < cost[road.index()]) {
                cost[road.index()] = g;
                parent[road.index()] = -1;
                startOf[road.index()] = start;
                open.add(new Entry(g, road.index()));
            }
        }
        while (!open.isEmpty()) {
            Entry entry = open.poll();
            if (entry.cost() > cost[entry.road()]) continue;
            if (best != null && entry.cost() >= best.cost()) break;
            DirectedRoad at = network.directed().get(entry.road());
            List<DirectedRoad> ways = network.leaving(at.end());
            for (DirectedRoad next : ways) {
                boolean back = next == network.reverse(at);
                if (back && ways.size() > 1) continue;
                double c = entry.cost() + (back ? BACK_COST : sharp(at, next) ? TURN_COST : 0);
                for (RoadEnd end : endsByRoad.getOrDefault(next.road().id(), List.of())) {
                    best = better(best, new Best(c + alongIn(next, end) * rate(next) + WALK_COST * end.walk(),
                            next, at.index(), null, end));
                }
                double g = c + next.length() * rate(next);
                if (g < cost[next.index()]) {
                    cost[next.index()] = g;
                    parent[next.index()] = at.index();
                    startOf[next.index()] = null;
                    open.add(new Entry(g, next.index()));
                }
            }
        }
        return best == null ? null : found(network, best, parent, startOf);
    }
```

  Constants: `WALK_COST` 2, `TURN_COST` 15, `BACK_COST` 60, guessed `rate` 1.5. `sharp` compares the last 12 blocks of
  one road with the first 12 of the next, at 60°. `found` follows `parent` back to the road whose `startOf` is set.
  The last road is added separately, so a route can use one road twice.
- [ ] Run the same command and expect PASS. If `thereIsARouteWhereverTheOneWayStreetsAllowOne` finds fewer than 190
  routes, look at the roads it names before changing the number: it probably means an error in the road data.
- [ ] Run `./gradlew build`. Commit: `Find the way by road`

## Task 6: Where to leave the road

**Files**
- Create: `MAIN/drive/RoadEnds.java`
- Modify: `MAIN/walk/coarse/CoarseSearch.java` (make `distance` public)
- Test: `TEST/drive/RoadEndsTest.java`, helper `TEST/drive/Ground.java`

**Interfaces**

```java
/** The roads of one network, ready to be asked which are the shortest walk from a destination. Any thread. */
public final class RoadEnds {
    public RoadEnds(RoadNetwork network);
    /** By walking; falls back to {@link #nearest} without a graph or a walk. Best first. */
    public List<RoadEnd> find(@Nullable CoarseGraph graph, Goal goal, int maxExpansions, long deadlineNanos);
    /** The nearest roads on the map. */
    public List<RoadEnd> nearest(Bounds destination);
}
```

- [ ] Write the helper and the failing tests:

```java
/** A walking graph of named areas, each the connected ground of one chunk. */
final class Ground {
    private final Map<String, ComponentId> ids = new HashMap<>();
    private final Map<String, Set<ComponentId>> edges = new HashMap<>();

    Ground area(String name, int x, int y, int z) {
        ids.put(name, new ComponentId(x >> 4, z >> 4, x, y, z));
        edges.put(name, new HashSet<>());
        return this;
    }

    Ground join(String a, String b) {
        edges.get(a).add(ids.get(b));
        edges.get(b).add(ids.get(a));
        return this;
    }

    /** Five joined areas along a north-south street: name0 to name4. */
    Ground street(String name, int x) {
        for (int i = 0; i < 5; i++) {
            area(name + i, x, 65, i * 16 + 8);
            if (i > 0) join(name + (i - 1), name + i);
        }
        return this;
    }

    CoarseGraph build() {
        Map<Long, List<CoarseNode>> chunks = new HashMap<>();
        ids.forEach((name, id) -> chunks.computeIfAbsent(ChunkKeys.key(id.chunkX(), id.chunkZ()), k -> new ArrayList<>())
                .add(new CoarseNode(id, id.y(), id.y() + 1, List.copyOf(edges.get(name)))));
        return CoarseGraph.of(chunks);
    }
}

/** A house between an alley (road 0, x=8) and a street (road 1, x=40). The alley is nearer; the door is on the street. */
class RoadEndsTest {
    private static final Goal HOUSE = new BoxGoal(18, 65, 34, 24, 68, 44);

    private static RoadNetwork roads(String alley, String street) {
        return new Roads().node(1, 8, 0).node(2, 8, 79).node(3, 40, 0).node(4, 40, 79)
                .road(1, 2, alley).road(3, 4, street).build();
    }

    private static Ground town() {
        return new Ground().street("alley", 8).street("street", 40).area("house", 22, 65, 40)
                .area("corner", 24, 65, 8).join("alley0", "corner").join("corner", "street0");
    }

    private static List<RoadEnd> find(RoadNetwork net, Ground ground, Goal goal) {
        return new RoadEnds(net).find(ground == null ? null : ground.build(), goal, 50_000, Long.MAX_VALUE);
    }

    private static List<Integer> ids(List<RoadEnd> ends) { return ends.stream().map(e -> e.road().id()).toList(); }

    @Test void endsOnTheStreetTheDoorOpensOnTo() {
        List<RoadEnd> ends = find(roads("plain", "plain"), town().join("house", "street2"), HOUSE);
        assertEquals(List.of(1), ids(ends));
        assertEquals(40, ends.getFirst().along(), 1.5);
        assertEquals(18, ends.getFirst().walk(), 1.5);
    }

    @Test void aRoomBesideTheAlleyIsNotTheAlley() {
        Ground ground = town().join("house", "street2").area("backRoom", 14, 65, 40).join("house", "backRoom");
        assertEquals(List.of(1), ids(find(roads("plain", "plain"), ground, HOUSE)));
    }

    @Test void anUpperFloorComesDownItsStairs() {
        Ground ground = town().join("house", "street2").area("flat", 22, 85, 41).join("flat", "house");
        List<RoadEnd> ends = find(roads("plain", "plain"), ground, new BoxGoal(18, 84, 34, 24, 88, 44));
        assertEquals(List.of(1), ids(ends));
        assertEquals(38, ends.getFirst().walk(), 2);
    }

    @Test void aHighwayIsOnlyUsedWhenNothingElseIsFound() {
        Ground ground = town().join("house", "street2");
        assertEquals(List.of(0), ids(find(roads("plain", "highway"), ground, HOUSE)));
        assertEquals(List.of(1), ids(find(roads("highway", "highway"), ground, HOUSE)));
    }

    @Test void withoutAGraphOrAWalkTheNearestRoadsAreUsed() {
        assertEquals(List.of(0, 1), ids(find(roads("plain", "plain"), null, HOUSE)));
        assertEquals(List.of(0, 1), ids(find(roads("plain", "plain"), town(), HOUSE)));
    }

    @Test void atMostEightRoadsAreKept() {
        Roads many = new Roads();
        for (int i = 0; i < 10; i++) many.node(2 * i, 25 + i, 0).node(2 * i + 1, 25 + i, 79).road(2 * i, 2 * i + 1);
        assertEquals(8, find(many.build(), null, HOUSE).size());
    }
}
```

- [ ] Run `./gradlew test --tests '*RoadEndsTest'`. Expect FAIL: no such class.
- [ ] Implement:
  1. **Index, in the constructor.** Walk each road a block at a time. Group the samples into *steps*: one for each
     time the road enters a chunk, with its lowest and highest `y`. Keep a map from chunk key to the steps in it.
  2. **Which ground is the road.** Worked out for a road the first time the search meets one of its steps, and kept
     for that call. A step's candidates are the chunk's nodes with `minY - 1 <= y + 1 <= maxY + 1` for some `y` of the
     step. Two candidates in consecutive steps are linked if they share an edge, or if one node has an edge to both,
     because a road can cross a chunk's corner. Find the longest linked run through each candidate with one pass
     forwards and one back. Keep a candidate if it is the only one in its step, or if its run is at least 3 steps and
     no other candidate in the step has a longer one. A room can look like the road for a chunk or two, not for three.
  3. **Search.** Dijkstra from `CoarsePlanner.goalNodes(graph, goal)`, all at cost 0, with `CoarseSearch.distance` as
     the edge cost. When a node is settled and is the ground of a road's step, the walk to that road is the parent's
     cost plus the distance from the parent's cell to the nearest sample of the step. For a goal node it is the
     smallest `goal.estimate` over the samples. Keep the smallest walk for each road.
  4. **Stop** at 400 blocks, at `maxExpansions`, at the deadline (read every 256 nodes), or once an ordinary road is
     found and the cost is 35 past its walk (12, plus a chunk's diagonal).
  5. **Choose.** Ordinary roads if there are any, otherwise highways. Sort by walk, keep those within 12 of the first,
     and at most 8. If that is empty, return `nearest(goal.bounds())`.
  6. **`nearest`** takes, for each road, the sample closest to the bounds horizontally, then step 5 with that distance
     as the walk.
- [ ] Run the same command and expect PASS. Run `./gradlew build`.
- [ ] Commit: `End a drive on the street the destination opens on to`

## Task 7: Following the route

**Files**
- Create in `MAIN/drive/`: `DriveSettings.java`, `DrivePolicy.java`, `DriveReadout.java`, `Bearing.java`,
  `HeightHint.java`, `Distances.java`
- Test: `TEST/drive/DrivePolicyTest.java`, `TEST/drive/DriveReadoutTest.java`, `TEST/drive/DriveSimulationTest.java`

**Interfaces**

```java
public record DriveSettings(boolean enabled, int turnWarningSeconds, int trailSeconds) {
    public static final DriveSettings DEFAULTS = new DriveSettings(true, 5, 4);
}
public final class DrivePolicy {
    public enum State { WAITING, CLOSE, OFF_NETWORK, NO_ROUTE, FOLLOWING, FINISHED }
    /** @param searched told how many nanoseconds each route search took */
    public DrivePolicy(RoadNetwork network, Bounds destination, LongConsumer searched);
    public void ends(List<RoadEnd> ends);                         // until then the state is WAITING
    public void tick(long nowMillis, Point player);               // once a tick
    public State state();
    public @Nullable RoadRoute route();                           // set only while FOLLOWING
    public double along();
    public double speed();                                        // blocks a second
    public @Nullable RoadPosition nearestRoad();                  // set only while OFF_NETWORK
    public boolean takeNoRouteMessage();                          // true once
}
public enum Bearing { AHEAD, RIGHT, BEHIND, LEFT;
    public static Bearing of(Point facing, Point from, Point to); // 45 degrees either side of ahead and behind
}
public record DriveReadout(Kind kind, @Nullable Turn turn, double distance, double left, @Nullable Bearing bearing) {
    public enum Kind { STRAIGHT, HEAD_TO_ROAD, CONTINUE, TURN_IN, TURN_NOW, ARRIVING }
    /** @param target the destination; @param direct the distance to it, as the walking label shows */
    public static DriveReadout of(DrivePolicy policy, DriveSettings settings, Point player, Point facing,
                                  Point target, double direct);
    /** Where the arrow points. */
    public static Point arrow(DrivePolicy policy, Point player, Point target);
    /** The trail ahead, one point every 2 blocks; empty unless FOLLOWING. */
    public static List<Point> trail(DrivePolicy policy, DriveSettings settings);
}
public final class HeightHint { public static int blocks(Bounds destination, double y); }   // up is positive, 0 is none
public final class Distances { public static String text(double blocks); }                 // "120m", "1.4km"
```

- [ ] Write the failing tests:

```java
class DrivePolicyTest {
    /** Road 0 runs east from (0,0) to (600,0). Road 1 goes south from its end to (600,600). */
    private final RoadNetwork net = new Roads().node(1, 0, 0).node(2, 600, 0).node(3, 600, 600)
            .road(1, 2).road(2, 3).build();
    private final List<Long> searches = new ArrayList<>();
    private final DrivePolicy policy = new DrivePolicy(net, new Bounds(610, 60, 290, 620, 70, 310), n -> searches.add(now));
    private long now = 1_000_000;

    private void ends() { policy.ends(List.of(new RoadEnd(net.roads().get(1), 300, 10))); }

    private void tick(double x, double z) {
        now += 50;
        policy.tick(now, new Point(x, 65, z));
    }

    /** Moves in a straight line at one block a tick, 20 a second. */
    private void move(double x1, double z1, double x2, double z2) {
        double length = Math.hypot(x2 - x1, z2 - z1);
        for (int i = 1; i <= length; i++) tick(x1 + (x2 - x1) * i / length, z1 + (z2 - z1) * i / length);
    }

    @Test void waitsForTheEnds() {
        tick(50, 0);
        assertEquals(DrivePolicy.State.WAITING, policy.state());
        ends();
        tick(50, 0);
        assertEquals(DrivePolicy.State.FOLLOWING, policy.state());
        assertEquals(550 + 300, policy.route().length(), 1e-9);
    }

    @Test void measuresSpeedOverHalfASecond() {
        ends();
        move(50, 0, 70, 0);
        assertEquals(20, policy.speed(), 0.1);
        assertEquals(20, policy.along(), 1.1);
    }

    @Test void staysOnTheRouteWithinTheWidthOfTheRoad() {
        ends();
        tick(50, 0);
        move(50, 12, 150, 12);
        assertEquals(1, searches.size());
    }

    @Test void searchesAgainAfterASecondOffTheRoute() {
        ends();
        move(50, 0, 100, 0);
        for (int i = 0; i < 19; i++) tick(100, 20);
        assertEquals(1, searches.size());
        for (int i = 0; i < 3; i++) tick(100, 20);
        assertEquals(2, searches.size());
    }

    @Test void searchesAgainAfterDrivingBackwards() {
        ends();
        move(50, 0, 200, 0);
        move(200, 0, 180, 0);
        assertEquals(1, searches.size());
        move(180, 0, 150, 0);
        assertEquals(2, searches.size());
    }

    @Test void searchesAreAtLeastASecondApart() {
        ends();
        move(50, 0, 100, 0);
        for (int i = 0; i < 200; i++) tick(100 + i % 2 * 5, 20);
        for (int i = 1; i < searches.size(); i++) assertTrue(searches.get(i) - searches.get(i - 1) >= 1000);
    }

    @Test void aTeleportSearchesAtOnce() {
        ends();
        tick(50, 0);
        tick(400, 0);
        assertEquals(2, searches.size());
        assertEquals(200 + 300, policy.route().length(), 1e-9);
    }

    @Test void offTheNetworkItNamesTheNearestRoadAndStartsWhenClose() {
        ends();
        tick(300, 60);
        assertEquals(DrivePolicy.State.OFF_NETWORK, policy.state());
        assertEquals(60, policy.nearestRoad().offset(), 1e-9);
        move(300, 60, 300, 20);
        assertEquals(DrivePolicy.State.FOLLOWING, policy.state());
    }

    @Test void finishesNearTheEndAndLetsThePlayerLookForASpace() {
        ends();
        move(600, 200, 600, 284);
        assertEquals(DrivePolicy.State.FOLLOWING, policy.state());
        move(600, 284, 600, 286);
        assertEquals(DrivePolicy.State.FINISHED, policy.state());
        int before = searches.size();
        move(600, 286, 600, 480);
        move(600, 480, 600, 120);
        assertEquals(before, searches.size());
        assertNull(policy.route());
        move(600, 120, 600, 90);
        assertEquals(before + 1, searches.size());
        assertEquals(DrivePolicy.State.FOLLOWING, policy.state());
    }

    @Test void veryCloseNeedsNoRoad() {
        ends();
        tick(600, 280);
        assertEquals(DrivePolicy.State.CLOSE, policy.state());
        assertTrue(searches.isEmpty());
    }

    @Test void noRouteIsSaidOnceAndTriedAgain() {
        RoadNetwork split = new Roads().node(1, 0, 0).node(2, 600, 0).node(3, 600, 200).node(4, 600, 600)
                .road(1, 2).road(3, 4).build();
        DrivePolicy stuck = new DrivePolicy(split, new Bounds(610, 60, 390, 620, 70, 410), n -> searches.add(now));
        stuck.ends(List.of(new RoadEnd(split.roads().get(1), 200, 10)));
        for (int i = 0; i < 190; i++) stuck.tick(now += 50, new Point(50, 65, 0));
        assertEquals(DrivePolicy.State.NO_ROUTE, stuck.state());
        assertEquals(1, searches.size());
        assertTrue(stuck.takeNoRouteMessage());
        for (int i = 0; i < 20; i++) stuck.tick(now += 50, new Point(50, 65, 0));
        assertEquals(2, searches.size());                         // ten seconds later
        assertFalse(stuck.takeNoRouteMessage());
    }
}

class DriveReadoutTest {
    @ParameterizedTest
    @CsvSource({"3.4, 3m", "9.4, 9m", "14, 10m", "116, 120m", "994, 990m", "996, 1.0km", "1449, 1.4km", "12340, 12.3km"})
    void distancesAreRoundedForReading(double blocks, String text) { assertEquals(text, Distances.text(blocks)); }

    @Test void theSideIsTheOneThePlayerSees() {
        Point east = new Point(1, 0, 0);
        Point here = new Point(0, 65, 0);
        assertEquals(Bearing.AHEAD, Bearing.of(east, here, new Point(40, 65, 10)));
        assertEquals(Bearing.RIGHT, Bearing.of(east, here, new Point(5, 65, 40)));
        assertEquals(Bearing.LEFT, Bearing.of(east, here, new Point(5, 65, -40)));
        assertEquals(Bearing.BEHIND, Bearing.of(east, here, new Point(-40, 65, 10)));
    }

    @Test void heightIsOnlyGivenWhenWhollyAboveOrBelow() {
        Bounds flat = new Bounds(0, 81, 0, 10, 85, 10);
        assertEquals(16, HeightHint.blocks(flat, 65));
        assertEquals(-15, HeightHint.blocks(flat, 100));
        assertEquals(0, HeightHint.blocks(flat, 83));
        assertEquals(0, HeightHint.blocks(flat, 80));
        assertEquals(0, HeightHint.blocks(new Bounds(0, -64, 0, 10, 319, 10), 65));
        assertEquals(0, HeightHint.blocks(new Bounds(0, Short.MIN_VALUE, 0, 10, Short.MAX_VALUE, 10), 65));
    }
}

/** Drives a car round a small city a tick at a time, obeying the guide. */
class DriveSimulationTest {
    /** Six by six junctions 100 apart; junction (column, row) is column + 10 * row. Row 2 is one-way eastwards. */
    private static final RoadNetwork CITY = city();

    private static RoadNetwork city() {
        Roads roads = new Roads();
        for (int c = 0; c < 6; c++) for (int r = 0; r < 6; r++) roads.node(c + 10 * r, c * 100, r * 100);
        for (int r = 0; r < 6; r++) for (int c = 0; c < 5; c++) roads.road(c + 10 * r, c + 1 + 10 * r, r == 2 ? "oneway" : "plain");
        for (int c = 0; c < 6; c++) for (int r = 0; r < 5; r++) roads.road(c + 10 * r, c + 10 * (r + 1));
        return roads.build();
    }

    private static final class Car {
        final DrivePolicy policy;
        final Point target;
        final double step;
        Point at = new Point(30, 65, 0);
        Point facing = new Point(1, 0, 0);
        long now;
        double driven;

        Car(double speed, int from, int to, Bounds destination) {
            step = speed / 20;
            policy = new DrivePolicy(CITY, destination, n -> { });
            target = new Point((destination.minX() + destination.maxX()) / 2.0, 65, (destination.minZ() + destination.maxZ()) / 2.0);
            Road road = CITY.roads().stream().filter(r -> r.from() == from && r.to() == to).findFirst().orElseThrow();
            policy.ends(List.of(new RoadEnd(road, 50, 10)));
            moveTo(at);
        }

        void moveTo(Point next) {
            if (next.distanceTo(at.x(), at.z()) > 1e-6) facing = new Point(next.x() - at.x(), 0, next.z() - at.z());
            at = next;
            policy.tick(now += 50, at);
        }

        /** Counts its own way along the route: at a corner, the nearest point to a lane can be slightly behind. */
        void obey() { moveTo(policy.route().lanePoint(driven += step)); }

        void straightOn() {
            double length = Math.hypot(facing.x(), facing.z());
            moveTo(new Point(at.x() + facing.x() / length * step, 65, at.z() + facing.z() / length * step));
        }

        DriveReadout readout() {
            return DriveReadout.of(policy, DriveSettings.DEFAULTS, at, facing, target, at.distanceTo(target.x(), target.z()));
        }
    }

    @ParameterizedTest
    @ValueSource(doubles = {8, 20, 36})
    void everyTurnIsAnnouncedInTimeAndTheCarArrives(double speed) {
        Car car = new Car(speed, 43, 44, new Bounds(345, 60, 408, 355, 70, 415));
        RoadRoute route = car.policy.route();
        assertFalse(route.turns().isEmpty());
        Map<Turn, Double> announced = new HashMap<>();
        for (int i = 0; i < 20_000 && car.policy.state() == DrivePolicy.State.FOLLOWING; i++) {
            car.obey();
            assertTrue(car.policy.route() == route || car.policy.route() == null, "searched again without a missed turn");
            DriveReadout readout = car.readout();
            if (readout.kind() == DriveReadout.Kind.TURN_IN || readout.kind() == DriveReadout.Kind.TURN_NOW) {
                announced.putIfAbsent(readout.turn(), car.policy.along());
            }
        }
        assertEquals(DrivePolicy.State.FINISHED, car.policy.state());
        double previous = 0;
        for (Turn turn : route.turns()) {
            assertTrue(announced.containsKey(turn), turn + " was never announced");
            double wanted = Math.min(Math.max(40, 5 * speed), turn.at() - previous) - 3 * car.step - 5;
            assertTrue(turn.at() - announced.get(turn) >= wanted, turn + " was announced at " + announced.get(turn));
            previous = turn.until();
        }
        assertEquals(DriveReadout.Kind.ARRIVING, car.readout().kind());
    }

    @ParameterizedTest
    @ValueSource(doubles = {8, 20, 36})
    void aMissedTurnIsReplacedWithinTwoSeconds(double speed) {
        Car car = new Car(speed, 32, 42, new Bounds(208, 60, 345, 215, 70, 355));
        RoadRoute missed = car.policy.route();
        assertEquals(1, missed.turns().size());
        while (car.readout().kind() != DriveReadout.Kind.TURN_NOW) car.obey();
        int ticksOff = 0;
        while (car.policy.route() == missed && ticksOff < 200) {
            car.straightOn();
            if (missed.nearest(car.policy.along(), car.at.x(), car.at.z()).distance() > 13) ticksOff++;
        }
        assertTrue(ticksOff <= 40, "took " + ticksOff + " ticks");
        assertNotNull(car.policy.route());
        assertNotEquals(TurnKind.U_TURN, car.policy.route().turns().getFirst().kind());
    }
}
```

- [ ] Run `./gradlew test --tests '*DrivePolicyTest' --tests '*DriveReadoutTest' --tests '*DriveSimulationTest'`.
  Expect FAIL: no such classes.
- [ ] Implement `DrivePolicy`:

```java
    public void tick(long now, Point player) {
        boolean jumped = !recent.isEmpty() && recent.getLast().distanceTo(player.x(), player.z()) > TELEPORT;
        if (jumped) {
            recent.clear();
        }
        recent.addLast(player);
        if (recent.size() > SPEED_TICKS + 1) {
            recent.removeFirst();
        }
        if (ends == null) {
            return;
        }
        switch (state) {
            case WAITING -> search(now, player);
            case CLOSE, FINISHED -> {
                if (anchor.distanceTo(player.x(), player.z()) > LEAVE) search(now, player);
            }
            case NO_ROUTE -> {
                if (jumped || now - lastSearch >= RETRY_MILLIS || anchor.distanceTo(player.x(), player.z()) > LEAVE) {
                    search(now, player);
                }
            }
            case OFF_NETWORK -> {
                nearestRoad = network.nearest(player.x(), player.z());
                if (jumped || now - lastSearch >= SEARCH_GAP_MILLIS
                        && !RoadSearch.starts(network, player, heading()).isEmpty()) {
                    search(now, player);
                }
            }
            case FOLLOWING -> follow(now, player, jumped);
        }
    }

    private void follow(long now, Point player, boolean jumped) {
        if (jumped) {
            search(now, player);
            return;
        }
        Line.Near near = route.nearest(along, player.x(), player.z());
        along = near.along();
        furthest = Math.max(furthest, along);
        boolean off = near.distance() > route.widthAt(along) / 2 + OFF_MARGIN || furthest - along >= BACKWARDS;
        if (!off) {
            offSince = -1;
            if (route.remaining(along) <= END) {
                enter(State.FINISHED, route.line().at(route.length()));
            }
        } else if (offSince < 0) {
            offSince = now;
        } else if (now - offSince >= OFF_MILLIS && now - lastSearch >= SEARCH_GAP_MILLIS) {
            search(now, player);
        }
    }

    private void search(long now, Point player) {
        if (distanceToDestination(player) < CLOSE_BY) {
            enter(State.CLOSE, destinationCentre);
            return;
        }
        lastSearch = now;
        List<RoadPosition> starts = RoadSearch.starts(network, player, heading());
        if (starts.isEmpty()) {
            enter(State.OFF_NETWORK, player);
            nearestRoad = network.nearest(player.x(), player.z());
            return;
        }
        long began = System.nanoTime();
        RoadSearch.Found found = RoadSearch.find(network, starts, ends);
        searched.accept(System.nanoTime() - began);
        if (found == null) {
            enter(State.NO_ROUTE, player);
            tellNoRoute = !toldNoRoute;
            toldNoRoute = true;
        } else {
            enter(State.FOLLOWING, player);
            route = found.route();
        }
    }
```

  `enter` sets the state and the anchor, and clears `route`, `nearestRoad`, `along`, `furthest` and `offSince`.
  `heading` is the movement over the kept positions, or null below 1 block (2 blocks a second). `speed` is that
  distance times 20, divided by the ticks it covers. Distance to the destination is horizontal, to the nearest edge of
  its bounds. Constants: `TELEPORT` 64, `SPEED_TICKS` 10, `LEAVE` 200, `RETRY_MILLIS` 10000, `SEARCH_GAP_MILLIS` and
  `OFF_MILLIS` 1000, `OFF_MARGIN` 8, `BACKWARDS` 25, `END` 15, `CLOSE_BY` 40.
- [ ] Implement `DriveReadout.of`:

| State | Readout |
|---|---|
| `WAITING`, `CLOSE`, `NO_ROUTE` | `STRAIGHT`, distance and left `direct` |
| `OFF_NETWORK` | `HEAD_TO_ROAD`, distance `nearestRoad().offset()`, left `direct` |
| `FINISHED` | `ARRIVING`, distance and left `direct`, bearing of `target` |
| `FOLLOWING`, next turn under 10 blocks away, or already in it | `TURN_NOW` |
| `FOLLOWING`, next turn within `max(40, speed × turnWarningSeconds)` | `TURN_IN` with its distance |
| `FOLLOWING` otherwise | `CONTINUE`, distance to the next turn or to the end |

  While following, `left` is `remaining(along) + walk()`. `arrow` is the lane point `clamp(0.7 × speed, 8, 30)` ahead
  while following, the nearest road's point off the network, and `target` otherwise. `trail` covers
  `clamp(trailSeconds × speed, 40, 120)` blocks of lane points.
- [ ] Implement `HeightHint` (`minY - floor(y)` above, `maxY - floor(y)` below, 0 when under 2 either way) and
  `Distances` (under 9.5 to the nearest block, then to 10, and `%.1fkm` with `Locale.ROOT` from 995).
- [ ] Run the same command and expect PASS. Run `./gradlew build`.
- [ ] Commit: `Follow a road route and say what comes next`

## Task 8: Settings and text

**Files**
- Create: `MAIN/config/DriveSettingsParser.java`, `MAIN/drive/bukkit/DriveLabel.java`
- Modify: `MAIN/config/ConfigLoader.java` (`MainConfig`, new `DrivingSection`, the `LoadedData` record and the call
  that builds it), `src/main/resources/config.yml` (after `walking-paths`), `src/main/resources/lang.yml`
- Test: `TEST/config/DriveSettingsParserTest.java`, `TEST/config/DriveTextTest.java`,
  `TEST/config/LoadedDataDisplayNameTest.java` (add `DriveSettings.DEFAULTS` to both constructor calls)

**Interfaces:** `LoadedData` gains a last component `DriveSettings drive`.
`static DriveSettings DriveSettingsParser.parse(ConfigLoader.DrivingSection, Consumer<String> warn)`.
`DriveLabel(LangService)` with `Component text(DriveReadout, TagResolver stop, int height)` and
`Component height(int blocks)` (empty for 0).

- [ ] Write the failing tests:

```java
class DriveSettingsParserTest {
    @Test void defaultsParseWithoutWarnings() {
        List<String> warnings = new ArrayList<>();
        assertEquals(DriveSettings.DEFAULTS, DriveSettingsParser.parse(new ConfigLoader.DrivingSection(), warnings::add));
        assertTrue(warnings.isEmpty());
    }

    @Test void outOfRangeFallsBackWithAWarningEach() {
        ConfigLoader.DrivingSection section = new ConfigLoader.DrivingSection();
        section.turnWarningSeconds = 1;
        section.trailSeconds = 11;
        List<String> warnings = new ArrayList<>();
        assertEquals(DriveSettings.DEFAULTS, DriveSettingsParser.parse(section, warnings::add));
        assertEquals(2, warnings.size());
        assertTrue(warnings.getFirst().contains("driving.turn-warning-seconds"), warnings.getFirst());
    }
}

/** Every key the label can ask for has text in the bundled lang.yml. */
class DriveTextTest {
    @Test void everyKeyHasText() {
        YamlConfiguration lang = YamlConfiguration.loadConfiguration(Path.of("src/main/resources/lang.yml").toFile());
        List<String> keys = new ArrayList<>(List.of("label", "label-end", "turn-in", "turn-now", "continue",
                "head-to-road", "up", "down", "no-route"));
        for (TurnKind kind : TurnKind.values()) keys.add("turn." + kind.key());
        for (Bearing bearing : Bearing.values()) keys.add("side." + bearing.name().toLowerCase(Locale.ROOT));
        for (String key : keys) assertNotNull(lang.getString("driving." + key), "driving." + key);
        assertFalse(lang.saveToString().toLowerCase(Locale.ROOT).contains("park here"));
    }
}
```

- [ ] Run `./gradlew test --tests '*DriveSettingsParserTest' --tests '*DriveTextTest'`. Expect FAIL.
- [ ] Implement. Add the `driving:` block from spec section 8 to `config.yml`, and this to `lang.yml`:

```yaml
driving:
  label: "<line><newline><stop> · <left> left"
  label-end: "<line><newline><stop>"
  turn-in: "<turn> in <distance>"
  turn-now: "<turn> now"
  continue: "Continue for <distance>"
  head-to-road: "Head to the road · <distance>"
  turn:
    keep-left: "Keep left"
    keep-right: "Keep right"
    bear-left: "Bear left"
    bear-right: "Bear right"
    turn-left: "Turn left"
    turn-right: "Turn right"
    u-turn: "Make a U-turn"
    roundabout: "Roundabout: take exit <exit>"
  side:
    ahead: "Ahead · <distance>"
    right: "On your right · <distance>"
    behind: "Behind you · <distance>"
    left: "On your left · <distance>"
  up: " · <blocks> blocks up"
  down: " · <blocks> blocks down"
  no-route: "<prefix><yellow>No way there by road, follow the arrow."
```

  `DriveLabel.text` fills `<line>` with the readout's message. It uses `label-end` for `ARRIVING` and `label` for the
  rest, then adds `height`. `STRAIGHT` never reaches it: Task 11 uses the ordinary GPS label for that.
- [ ] Run the same command and expect PASS. Run `./gradlew build`.
- [ ] Commit: `Add driving settings and text`

## Task 9: A trail renderer both guides can use

**Files**
- Modify: `MAIN/walk/bukkit/TrailRenderer.java`, `MAIN/walk/bukkit/ParticleStyle.java`,
  `MAIN/walk/bukkit/WalkGuide.java`, `MAIN/navigation/NavigationService.java` (`updateWalkGuide`, `trailRenderer`)

**Interfaces**

```java
// TrailRenderer: call every tick; asks for the points only on the ticks it draws.
public void render(Player player, Supplier<Trail> trail, long tick);
/** @param end where to draw the end marker, or null; @param farSighted send past the client's usual 32 blocks */
public record Trail(List<Vector> points, @Nullable Vector end, boolean farSighted) {}
// WalkGuide
public TrailRenderer.Trail trail();
// ParticleStyle
public void spawn(Player player, double x, double y, double z, int count, boolean farSighted);
```

This changes no behaviour, and drawing particles needs a server, so there is no unit test.

- [ ] Move the choice of cells into `WalkGuide.trail()`: from `cursor()` for `trailLength()` cells, each at `x + 0.5`,
  `y + 0.2`, `z + 0.5`. The end marker is at `y + 0.5`, and only when the route is complete and its last cell is in
  range. With no visible route, the list is empty.
- [ ] `TrailRenderer` keeps the refresh interval, the pulse and the count of 6 at the end. `ParticleStyle.spawn` uses
  Paper's `spawnParticle(particle, x, y, z, count, 0, 0, 0, 0, data, farSighted)`, which is in 26.3's `Player`.
- [ ] `NavigationService.trailRenderer()` builds the renderer from `plugin.getLoadedData().walk()` and rebuilds it when
  that object changes, so driving has a trail even with `walking-paths.enabled: false`.
- [ ] Run `./gradlew build` and expect BUILD SUCCESSFUL. Then run `./gradlew runServer`, use `/gps` on foot, and check
  the trail, the pulse and the end marker look as before.
- [ ] Commit: `Let the trail renderer draw any line of points`

## Task 10: Who is in a land vehicle

**Files**
- Create: `src/vehiclesApi/java/com/minecraftcitiesnetwork/vehicles/api/` with `VehiclesApi.java`,
  `VehicleRef.java`, `VehicleKind.java`, `VehicleTerrain.java`
- Create: `MAIN/drive/TravelMode.java`, `MAIN/drive/LandVehicles.java`, `MAIN/drive/bukkit/VehiclesBridge.java`
- Modify: `build.gradle.kts`, `src/main/resources/paper-plugin.yml`
- Test: `TEST/drive/LandVehiclesTest.java`

**Interfaces**

```java
public enum TravelMode { ON_FOOT, DRIVING, OTHER;
    public static TravelMode of(boolean inVehicle, boolean inLandVehicle);
}
/** Asks the Vehicles plugin, and stops asking if its version is too old. P is the player. */
public final class LandVehicles<P> {
    public LandVehicles(Predicate<P> vehicles, Consumer<String> warn);
    public boolean carries(P player);
    public boolean available();
}
public final class VehiclesBridge implements Predicate<Player> {}
```

- [ ] Write the failing test:

```java
class LandVehiclesTest {
    @Test void anOldVehiclesIsReportedOnce() {
        List<String> warnings = new ArrayList<>();
        LandVehicles<String> vehicles = new LandVehicles<>(p -> { throw new NoSuchMethodError("terrain"); }, warnings::add);
        assertTrue(vehicles.available());
        assertFalse(vehicles.carries("a"));
        assertFalse(vehicles.carries("b"));
        assertFalse(vehicles.available());
        assertEquals(1, warnings.size());
        assertTrue(warnings.getFirst().contains("1.1.0"), warnings.getFirst());
    }

    @Test void theModeFollowsTheVehicle() {
        assertEquals(TravelMode.ON_FOOT, TravelMode.of(false, false));
        assertEquals(TravelMode.DRIVING, TravelMode.of(true, true));
        assertEquals(TravelMode.OTHER, TravelMode.of(true, false));
    }
}
```

- [ ] Run `./gradlew test --tests '*LandVehiclesTest'`. Expect FAIL: no such classes.
- [ ] Declare only what the bridge calls. A comment in each file says that the Vehicles plugin has the real one, that
  this copy is never shipped, and that it goes once Vehicles publishes its API:

```java
public interface VehiclesApi {
    @Nullable VehicleRef vehicleOf(@NotNull Entity part);
    @Nullable VehicleRef drivenBy(@NotNull Player player);
}
public interface VehicleRef { @NotNull VehicleKind kind(); }
public interface VehicleKind { @NotNull VehicleTerrain terrain(); }
public enum VehicleTerrain { LAND, WATER, AIR, RAIL }
```

```kotlin
// build.gradle.kts, before dependencies. The Vehicles repository is private, so its API is declared here by hand.
val vehiclesApi: SourceSet by sourceSets.creating

// dependencies
    "vehiclesApiCompileOnly"("io.papermc.paper:paper-api:26.3.build.222-stable")
    "vehiclesApiCompileOnly"("org.jetbrains:annotations:26.0.2")
    compileOnly(vehiclesApi.output)
```

```yaml
# paper-plugin.yml, under dependencies.server
    Vehicles:
      required: false
      load: BEFORE
      join-classpath: true
```

```java
/** The only class that uses the Vehicles plugin's types. Load it only when Vehicles is enabled. */
public final class VehiclesBridge implements Predicate<Player> {
    @Override
    public boolean test(Player player) {
        Entity seat = player.getVehicle();
        VehiclesApi api = Bukkit.getServicesManager().load(VehiclesApi.class);
        if (seat == null || api == null) {
            return false;
        }
        VehicleRef vehicle = api.drivenBy(player);
        if (vehicle == null) {
            vehicle = api.vehicleOf(seat);
        }
        return vehicle != null && vehicle.kind().terrain() == VehicleTerrain.LAND;
    }
}
```

  `LandVehicles.carries` catches `LinkageError`, warns "Road guidance needs Vehicles 1.1.0 or newer; it is off until
  the server restarts", and answers false from then on.
- [ ] Run the same command and expect PASS. Run `./gradlew build`, then
  `unzip -l build/libs/Directions-*.jar | grep -c vehicles/api` and expect `0`.
- [ ] Compare the declarations with the real ones: build the API in `../Vehicles-terrain` with
  `./gradlew :vehicles-api:jar`, run `javap` on the four types in both places, and check that each declared method has
  the same name, parameters and return type.
- [ ] Commit: `Ask the Vehicles plugin who is driving`

## Task 11: Put it together

**Files**
- Create in `MAIN/drive/bukkit/`: `RoadNetworks.java`, `DriveGuide.java`
- Modify: `MAIN/walk/bukkit/WalkSearchService.java`, `MAIN/navigation/Session.java`,
  `MAIN/navigation/NavigationService.java`, `MAIN/DirectionsPlugin.java`, `MAIN/command/DirectionsCommand.java`
- Test: `TEST/drive/RoadNetworksTest.java`

**Interfaces**

```java
/** The road files in one folder, read when made. Uses no server classes, so it can be tested. */
public final class RoadNetworks {
    public record Roads(RoadNetwork network, RoadEnds ends) {}
    public RoadNetworks(Path folder, Consumer<String> warn);
    public @Nullable Roads in(String world);
    public void searched(long nanos);
    public String describe(String world);                         // "Roads in Reveille: 1390, slowest route search 1.2 ms"
}
// WalkSearchService, main thread; completes on the main thread and never exceptionally
public CompletableFuture<List<RoadEnd>> roadEnds(World world, RoadEnds roads, Goal goal);

/** Guides one player by road to one destination, in one world. Main thread. */
public final class DriveGuide {
    public DriveGuide(RoadNetworks networks, RoadNetworks.Roads roads, World world, Goal goal,
                      DriveSettings settings, @Nullable WalkSearchService walking);
    public World world();
    public void tick(Player player);
    public DriveReadout readout(Player player, Location target, double direct);
    public Location arrowTarget(Player player, Location target);
    public TrailRenderer.Trail trail();                           // farSighted, no end marker
    public boolean takeNoRouteMessage();
}
```

- [ ] Write the failing test:

```java
class RoadNetworksTest {
    @TempDir Path folder;

    @Test void readsGoodFilesAndWarnsOnceAboutABadOne() throws Exception {
        Files.copy(Path.of("road-network/Reveille.json"), folder.resolve("Reveille.json"));
        Files.writeString(folder.resolve("Broken.json"), "{\"version\":9}");
        Files.writeString(folder.resolve("notes.txt"), "not a road file");
        List<String> warnings = new ArrayList<>();
        RoadNetworks networks = new RoadNetworks(folder, warnings::add);
        assertEquals(1390, networks.in("Reveille").network().roads().size());
        assertNull(networks.in("Broken"));
        assertNull(networks.in("world"));
        assertEquals(1, warnings.size());
        assertTrue(warnings.getFirst().contains("Broken.json") && warnings.getFirst().contains("version 9"));
    }

    @Test void aMissingFolderIsFine() {
        List<String> warnings = new ArrayList<>();
        assertNull(new RoadNetworks(folder.resolve("none"), warnings::add).in("Reveille"));
        assertTrue(warnings.isEmpty());
    }

    @Test void describesTheSlowestSearch() {
        RoadNetworks networks = new RoadNetworks(folder, w -> { });
        networks.searched(1_200_000);
        networks.searched(300_000);
        assertEquals("Roads in world: 0, slowest route search 1.2 ms", networks.describe("world"));
    }
}
```

- [ ] Run `./gradlew test --tests '*RoadNetworksTest'`. Expect FAIL: no such class.
- [ ] Implement `RoadNetworks`.
- [ ] Implement `WalkSearchService.roadEnds`: on `executor`, call `roads.find(graph, goal,
  settings.coarse().maxExpansions(), System.nanoTime() + settings.timeBudgetMillis() * 1_000_000L)`, with the same
  `graph` as `plan` uses, and complete through `toMain`. If the service is stopped, refuses the task or fails,
  complete with `roads.nearest(goal.bounds())`, and log a failure as `plan` does.
- [ ] Implement `DriveGuide`. The constructor asks for the ends: through `walking.roadEnds(...)`, or directly from
  `roads.ends().nearest(goal.bounds())` when `walking` is null. The answer goes to `policy.ends(...)`. Nothing has to be
  cancelled on a reload: a guide that was dropped gets its answer and nobody reads it.
- [ ] `Session`: add `@Nullable DriveGuide driveGuide()`, `setDriveGuide(DriveGuide)`, `TravelMode mode()` (starts
  `ON_FOOT`) and `setMode(TravelMode)`. `clearGuide()` also clears the drive guide.
- [ ] `DirectionsPlugin`: make `LandVehicles<Player>` in `onEnable`, with `VehiclesBridge` only if
  `isPluginEnabled("Vehicles")`, otherwise null. `reloadDirectionsData` makes a new `RoadNetworks` from
  `getDataFolder().toPath().resolve("roads")` before `dropGuides()`. Add getters for both.
- [ ] `NavigationService.tick`: replace the block from `updateWalkGuide` to `updateArrow` with:

```java
            RoadNetworks.Roads roads = roadsFor(session, player);
            TravelMode mode = roads == null ? TravelMode.ON_FOOT
                    : TravelMode.of(player.isInsideVehicle(), plugin.getLandVehicles().carries(player));
            if (mode != session.mode()) {
                session.clearGuide();
                session.setMode(mode);
            }
            Location arrowTarget = targetLoc;
            Component label = null;
            double walkRemaining = -1;
            boolean approximate = false;
            if (mode == TravelMode.DRIVING) {
                DriveGuide guide = updateDriveGuide(session, player, regionManager, roads);
                if (guide != null) {
                    DriveReadout readout = guide.readout(player, targetLoc,
                            distanceToCurrentLeg(player.getLocation(), regionManager, currentTarget, targetLoc));
                    arrowTarget = guide.arrowTarget(player, targetLoc);
                    if (readout.kind() != DriveReadout.Kind.STRAIGHT) {
                        label = driveLabel.text(readout, lang.waypointLabel("stop", plugin.getLoadedData(), currentTarget),
                                readout.kind() == DriveReadout.Kind.ARRIVING
                                        ? heightTo(session, player, regionManager) : 0);
                    }
                }
            } else if (mode == TravelMode.ON_FOOT) {
                WalkGuide guide = updateWalkGuide(session, player, regionManager);
                if (guide != null && guide.visibleRoute() != null) {
                    arrowTarget = guide.arrowTarget(player);
                    walkRemaining = guide.remaining(player);
                    approximate = guide.approximate();
                }
            }
            if (label == null) {
                label = arrowLabelText(session, currentTarget, player.getLocation(), walkRemaining, approximate);
                if (session.gps() && walkRemaining < 0) {
                    label = label.append(driveLabel.height(heightTo(session, player, regionManager)));
                }
            }
            maybeSendUpcomingStopHint(player, session, regionManager, currentTarget, targetLoc);
            updateArrow(player, session, arrowTarget, label);
```

  - `roadsFor` is null unless all of these hold: the session is `gps()`, `driving.enabled` is on, `getLandVehicles()`
    is there and `available()`, and the player's world has roads. Null keeps today's code path.
  - `updateDriveGuide` makes a guide when there is none or it belongs to another world, from
    `WalkGoals.forWaypoint(...)`. It returns null if that goal is null. Then it ticks the guide, sends
    `driving.no-route` if asked, and draws `guide.trail()`.
  - `heightTo` is `HeightHint.blocks(goal.bounds(), player.getLocation().getY())`, or 0 without a goal.
- [ ] `/directions debug walk` adds `networks.describe(world)` for a player's world, and nothing for the console.
- [ ] Run the same command and expect PASS. Run `./gradlew build`, then the whole suite once more:
  `./gradlew test --rerun-tasks`.
- [ ] Commit: `Guide /gps and /compass by road in a land vehicle`

## Task 12: Documentation, version and in-game checks

**Files:** `README.md`, `build.gradle.kts` (2.2.0 to 2.3.0)

- [ ] Add a README section, "Driving", after "Walking trails": what players see; that it needs Vehicles 1.1.0 and
  `plugins/Directions/roads/<world>.json`; that `road-network/Reveille.json` is Reveille's file; how to correct a road
  (edit `road-network/reveille-roads.json`, run `plugin_roads.py`, copy the file, `/directions reload`); the `driving:`
  settings; and the limits from spec section 13 that a server owner would notice: slip roads, lifts, car parks. In
  "Testing", change "Paper 1.21.8" to "Paper 26.3".
- [ ] Set the version. Run `./gradlew build`. Commit: `Document driving and set version 2.3.0`
- [ ] Prepare the dev server. In `../Vehicles-terrain` run `./gradlew build`, then copy the plugin jar into
  `run/plugins/`. Copy `road-network/Reveille.json` to `run/plugins/Directions/roads/`. The world must be named
  `Reveille`, or the file renamed to match it. None of this is committed.
- [ ] Run `./gradlew runServer` and go through the nine checks in spec section 11. A person has to drive, so the
  results are reported as "checked by" whoever did, or as "not checked".
- [ ] For each problem found: write a failing test if pure code can show it, fix it, and commit it on its own.

---

## Every requirement has a task

| Spec | Task |
|---|---|
| 3 modes, passengers, changing mode | 10, 11 |
| 3.1 Vehicles API, missing or old Vehicles | 1, 10 |
| 4 road file, loading, rejecting | 3, 11 |
| 5.1 start by height and heading | 5 |
| 5.1 end by shortest walk | 6, 11 |
| 5.2 search, costs, 5 ms, no route | 5, 7 |
| 6.1 position, missed turns, teleports, speed | 7 |
| 6.2 turns, roundabouts, merged junctions | 4 |
| 6.3 label, arrow, trail | 4 (lane), 7, 8, 9 |
| 6.4 both ends, height, close already | 7, 8, 11 |
| 7 layout, purity | 2, and each task |
| 8 settings, text, debug line | 8, 11 |
| 10 errors | 3, 7, 8, 10, 11 |
| 11 tests, in-game checks | each task, 12 |
| 12 delivery | 1, 12; `road-network/` is committed |
