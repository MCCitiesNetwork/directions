package com.minecraftcitiesnetwork.directions.drive;

import com.minecraftcitiesnetwork.directions.walk.BoxGoal;
import com.minecraftcitiesnetwork.directions.walk.Goal;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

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

    @Test
    void endsOnTheStreetTheDoorOpensOnTo() {
        List<RoadEnd> ends = find(roads("plain", "plain"), town().join("house", "street2"), HOUSE);
        Assertions.assertEquals(List.of(1), ids(ends));
        Assertions.assertEquals(40, ends.getFirst().along(), 1.5);
        Assertions.assertEquals(18, ends.getFirst().walk(), 1.5);
    }

    @Test
    void aRoomBesideTheAlleyIsNotTheAlley() {
        Ground ground = town().join("house", "street2").area("backRoom", 14, 65, 40).join("house", "backRoom");
        Assertions.assertEquals(List.of(1), ids(find(roads("plain", "plain"), ground, HOUSE)));
    }

    @Test
    void anUpperFloorComesDownItsStairs() {
        Ground ground = town().join("house", "street2").area("flat", 22, 85, 41).join("flat", "house");
        List<RoadEnd> ends = find(roads("plain", "plain"), ground, new BoxGoal(18, 84, 34, 24, 88, 44));
        Assertions.assertEquals(List.of(1), ids(ends));
        Assertions.assertEquals(38, ends.getFirst().walk(), 2);
    }

    @Test
    void aHighwayIsOnlyUsedWhenNothingElseIsFound() {
        Ground ground = town().join("house", "street2");
        Assertions.assertEquals(List.of(0), ids(find(roads("plain", "highway"), ground, HOUSE)));
        Assertions.assertEquals(List.of(1), ids(find(roads("highway", "highway"), ground, HOUSE)));
    }

    @Test
    void aClosedRoadIsOnlyUsedWhenNothingElseIsFound() {
        // The alley is right outside, and the street a walk past it.
        Ground ground = town().join("house", "alley2");
        Assertions.assertEquals(List.of(0), ids(find(roads("plain", "plain"), ground, HOUSE)));
        Assertions.assertEquals(List.of(1), ids(find(roads("closed", "plain"), ground, HOUSE)));
        Assertions.assertEquals(List.of(0), ids(find(roads("closed", "closed"), ground, HOUSE)));
        Assertions.assertEquals(List.of(0), ids(find(roads("closed", "highway"), ground, HOUSE)));
        Assertions.assertEquals(List.of(1), ids(find(roads("closed", "plain"), null, HOUSE)));
    }

    @Test
    void withoutAGraphOrAWalkTheNearestRoadsAreUsed() {
        Assertions.assertEquals(List.of(0, 1), ids(find(roads("plain", "plain"), null, HOUSE)));
        Assertions.assertEquals(List.of(0, 1), ids(find(roads("plain", "plain"), town(), HOUSE)));
    }

    @Test
    void atMostEightRoadsAreKept() {
        Roads many = new Roads();
        for (int i = 0; i < 10; i++) many.node(2 * i, 25 + i, 0).node(2 * i + 1, 25 + i, 79).road(2 * i, 2 * i + 1);
        Assertions.assertEquals(8, find(many.build(), null, HOUSE).size());
    }
}
