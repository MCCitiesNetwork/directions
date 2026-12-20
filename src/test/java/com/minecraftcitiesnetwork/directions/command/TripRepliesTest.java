package com.minecraftcitiesnetwork.directions.command;

import com.minecraftcitiesnetwork.directions.DirectionsData;
import com.minecraftcitiesnetwork.directions.config.DirectionsSettings;
import com.minecraftcitiesnetwork.directions.drive.DriveSettings;
import com.minecraftcitiesnetwork.directions.drive.bukkit.RoadNetworks;
import com.minecraftcitiesnetwork.directions.graph.TransitGraph;
import com.minecraftcitiesnetwork.directions.i18n.TestMessages;
import com.minecraftcitiesnetwork.directions.model.CostModel;
import com.minecraftcitiesnetwork.directions.model.Line;
import com.minecraftcitiesnetwork.directions.model.Stop;
import com.minecraftcitiesnetwork.directions.navigation.LegKind;
import com.minecraftcitiesnetwork.directions.navigation.TripPlanner;
import com.minecraftcitiesnetwork.directions.navigation.TripResult;
import com.minecraftcitiesnetwork.directions.navigation.Waypoint;
import com.minecraftcitiesnetwork.directions.walk.WalkSettings;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/** Plans trips on a small network, and reads what the player is told. */
class TripRepliesTest {
    private static final String PREFIX = "DIRECTIONS » ";
    private static final List<Line> LINES = List.of(new Line("red", "bus", CostModel.DISTANCE, List.of("west", "east")));
    private static final Map<String, Stop> STOPS = Map.of(
            "west", new Stop("west", "world", 0, 0, Set.of("red")),
            "east", new Stop("east", "world", 2000, 0, Set.of("red")));
    private static final TransitGraph GRAPH = new TransitGraph(STOPS.values(), LINES, 50, 150, "strict");

    private final List<Component> said = new ArrayList<>();
    private final Audience player = new Audience() {
        @Override
        public void sendMessage(Component message) {
            said.add(message);
        }
    };
    private final TripReplies replies = new TripReplies(TestMessages.shipped(), new AtomicReference<>(new DirectionsData(
            new DirectionsSettings(50, 150, 5, 15, 5, 5, "strict", Map.of("red", Component.text("Red Line")), Map.of(),
                    LINES, STOPS, WalkSettings.DEFAULTS, DriveSettings.DEFAULTS),
            GRAPH, new RoadNetworks(Path.of("no-such-folder"), w -> { }))));

    private static TripResult plan(double startX, double destX, Waypoint destination) {
        return TripPlanner.plan(GRAPH, new TripPlanner.Start("world", startX, 30, Map.of("west", Math.hypot(startX, 30)), false),
                destX, 0, destination);
    }

    private List<String> texts() {
        return said.stream().map(TestMessages::text).toList();
    }

    @Test
    void aRideIsSpelledOutStepByStep() {
        TripResult trip = plan(0, 2100, new Waypoint.Coordinates(2100, 64, 0, false));
        Assertions.assertEquals(List.of(LegKind.WALK, LegKind.RIDE, LegKind.WALK),
                ((TripResult.ByTransit) trip).legs().stream().map(leg -> leg.kind()).toList());
        replies.byTransit(player, trip);
        Assertions.assertEquals(List.of(
                PREFIX + "Here is how to get to 2100, 0!",
                PREFIX + "Navigation started to 2100, 0.",
                "  1. Walk to West (30 blocks N).",
                "  2. Take Red Line from West to East.",
                "  3. Walk to 2100, 0 from East.",
                "  Prefer a direct arrow? Switch to GPS (/compass 2100 0)"), texts());
        Assertions.assertEquals(ClickEvent.runCommand("/compass 2100 0"), said.getLast().clickEvent());
    }

    @Test
    void aFarDestinationIsWarnedOf() {
        replies.byTransit(player, plan(0, 3000, new Waypoint.Region("Villa")));
        Assertions.assertTrue(texts().contains("  ⚠ Destination has no nearby stop; using nearest stop."), texts().toString());
        Assertions.assertEquals(ClickEvent.runCommand("/gps Villa"), said.getLast().clickEvent());
    }

    @Test
    void whenNoStopHelpsItIsAWalk() {
        TripResult trip = plan(0, 40, new Waypoint.Region("park"));
        Assertions.assertInstanceOf(TripResult.OnFoot.class, trip);
        replies.byTransit(player, trip);
        Assertions.assertEquals("  1. Walk directly to park (50 blocks NE).", texts().get(1));
    }

    @Test
    void oneBlockIsNotBlocks() {
        replies.direct(player, new TripResult.OnFoot(new Waypoint.Region("park"), 1, 0));
        Assertions.assertEquals("  1. Walk directly to park (1 block E).", texts().getFirst());
    }

    @Test
    void withoutAStopInTheWorldTheArrowLeadsThere() {
        TripResult trip = TripPlanner.plan(GRAPH, new TripPlanner.Start("nether", 0, 0, Map.of(), true), 10, 10,
                new Waypoint.Region("fort"));
        Assertions.assertEquals(new TripResult.NoTransit(new Waypoint.Region("fort")), trip);
        replies.byTransit(player, trip);
        Assertions.assertEquals(PREFIX + "No transit route available to fort. Follow the direct arrow instead.", texts().getLast());
    }

    @Test
    void whatAPlayerTypedIsNotReadAsMarkup() {
        replies.direct(player, new TripResult.NoSuchRegion("<red>x"));
        Assertions.assertEquals(List.of(PREFIX + "<red>x is not a valid destination in this world."), texts());
    }

    @Test
    void gpsAndCompassSayWhichOfThemStarted() {
        replies.direct(player, new TripResult.Direct(new Waypoint.Region("west")));
        replies.direct(player, new TripResult.Direct(new Waypoint.Coordinates(1.5, 64, -2, true)));
        Assertions.assertEquals(List.of(PREFIX + "GPS set to West. Follow the arrow.",
                PREFIX + "Compass set to 1.5, 64, -2. Follow the arrow."), texts());
    }
}
