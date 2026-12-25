package com.minecraftcitiesnetwork.directions.drive;

import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class RoadCheckTest {
    private static final RoadCheck.Size CAR = RoadCheck.Size.CAR;

    /** A crossroads at 200, 0 with arms 200 long, and a dead end south of 400, 0. */
    private static RoadNetwork city() {
        return new Roads().node(0, 0, 0).node(1, 200, 0).node(2, 400, 0).node(3, 200, -200).node(4, 200, 200)
                .node(5, 400, 150).road(0, 1).road(1, 2).road(3, 1).road(1, 4, "oneway").road(2, 5).build();
    }

    @Test
    void everyLaneAndEveryTurnIsAPiece() {
        List<RoadCheck.Piece> pieces = RoadCheck.pieces(city());
        // Roads 0, 1, 2 and 4 both ways, and the one-way road 3 one way.
        Assertions.assertEquals(9, pieces.stream().filter(p -> p.kind() == RoadCheck.Kind.LANE).count());
        List<String> turns = pieces.stream().filter(p -> p.kind() == RoadCheck.Kind.TURN).map(RoadCheck.Piece::name).toList();
        // Into the crossroads from 0, 1 and 2, out along the others, but never back where it came from.
        Assertions.assertTrue(turns.contains("0+ 3+"));
        Assertions.assertTrue(turns.contains("2+ 0-"));
        Assertions.assertFalse(turns.contains("0+ 0-"));
        // Nothing drives the one-way road backwards.
        Assertions.assertTrue(turns.stream().noneMatch(t -> t.contains("3-")));
        // At a dead end it can only turn back.
        Assertions.assertTrue(turns.contains("4+ 4-"));
        // At 400, 0 from road 1 it goes on along road 4: there is another way, so it does not turn back.
        Assertions.assertTrue(turns.contains("1+ 4+"));
        Assertions.assertFalse(turns.contains("1+ 1-"));
    }

    @Test
    void aTurnRunsFromBeforeTheJunctionToAfterIt() {
        RoadCheck.Piece turn = RoadCheck.pieces(city()).stream().filter(p -> p.name().equals("0+ 3+")).findFirst().orElseThrow();
        Assertions.assertEquals(2 * RoadCheck.BEYOND, turn.route().length(), 1e-6);
    }

    private static RoadCheck.Piece piece(String name) {
        return RoadCheck.pieces(city()).stream().filter(p -> p.name().equals(name)).findFirst().orElseThrow();
    }

    @Test
    void aTurnOffAShortRoadRunsUpAlongTheRoadBefore() {
        RoadNetwork city = new Roads().node(0, 0, 0).node(1, 200, 0).node(2, 220, 0).node(3, 220, 200).node(4, 200, -200)
                .road(0, 1).road(1, 2).road(2, 3).road(4, 1).build();
        RoadCheck.Piece turn = RoadCheck.pieces(city).stream().filter(p -> p.name().equals("1+ 2+")).findFirst().orElseThrow();
        // From road 0, which goes straight on into road 1, and not from road 3, which turns into it.
        Assertions.assertEquals(0, turn.route().stretches().getFirst().road().road().id());
        Assertions.assertEquals(2 * RoadCheck.BEYOND, turn.route().length(), 1e-6);
    }

    @Test
    void anOpenRoadPasses() {
        RoadCheck.Result result = RoadCheck.drive(piece("0+ 3+"), new LaneFitterTest.Yard(), CAR);
        Assertions.assertEquals(RoadCheck.Verdict.PASSES, result.verdict(), result.toString());
    }

    @Test
    void aWallAcrossTheRoadFailsWhereItStands() {
        LaneFitterTest.Yard yard = new LaneFitterTest.Yard();
        for (int z = -10; z < 10; z++) yard.put(100, 64, z, 1.5);
        RoadCheck.Result result = RoadCheck.drive(piece("0+"), yard, CAR);
        Assertions.assertEquals(RoadCheck.Verdict.FAILS, result.verdict(), result.toString());
        Assertions.assertEquals(100, result.where().x(), 8);
    }

    @Test
    void backingUpIsNotCountedAsSpeed() {
        LaneFitterTest.Yard yard = new LaneFitterTest.Yard();
        for (int z = -10; z < 10; z++) yard.put(100, 64, z, 1.5);
        RoadCheck.Result result = RoadCheck.drive(piece("0+"), yard, CAR);
        Assertions.assertEquals(0, result.slowest(), 1e-9, result.toString());
    }

    @Test
    void wallsTooCloseToMoveOverBetweenMakeItCrawl() {
        LaneFitterTest.Yard yard = new LaneFitterTest.Yard();
        for (int z = 0; z < 20; z++) yard.put(100, 64, z, 1.5);
        for (int z = -20; z < 0; z++) yard.put(111, 64, z, 1.5);
        RoadCheck.Result result = RoadCheck.drive(piece("0+"), yard, CAR);
        Assertions.assertNotEquals(RoadCheck.Verdict.PASSES, result.verdict(), result.toString());
        Assertions.assertNotEquals(RoadCheck.Verdict.FAILS, result.verdict(), result.toString());
        Assertions.assertTrue(result.way() > 0, result.toString());
    }

    @Test
    void brakingForTheEndIsNotSlowness() {
        RoadCheck.Result result = RoadCheck.drive(piece("0+"), new LaneFitterTest.Yard(), CAR);
        Assertions.assertEquals(CAR.vehicle().speed() * 20, result.slowest(), 1);
    }

    @Test
    void placesGatherWhatGoesWrongNearTogether() {
        Point here = new Point(10, 64, 10);
        List<RoadCheck.Result> results = List.of(
                new RoadCheck.Result("a", CAR, RoadCheck.Verdict.FAILS, here, 0, 0, 0),
                new RoadCheck.Result("b", CAR, RoadCheck.Verdict.TOUCHES, new Point(14, 64, 12), 0, 0, 0),
                new RoadCheck.Result("c", CAR, RoadCheck.Verdict.CRAWLS, new Point(90, 64, 10), 0, 0, 0),
                new RoadCheck.Result("d", CAR, RoadCheck.Verdict.PASSES, here, 0, 0, 0));
        List<RoadCheck.Place> places = RoadCheck.places(results);
        Assertions.assertEquals(2, places.size());
        Assertions.assertEquals(List.of("a", "b"), places.getFirst().pieces());
        Assertions.assertEquals(RoadCheck.Verdict.FAILS, places.getFirst().worst());
    }
}
