package com.minecraftcitiesnetwork.directions.walk;

import com.minecraftcitiesnetwork.directions.walk.GuidePolicy.Observation;
import com.minecraftcitiesnetwork.directions.walk.GuidePolicy.Reason;
import com.minecraftcitiesnetwork.directions.walk.GuidePolicy.SearchOrder;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

class GuidePolicyTest {
    private static final GuidePolicy.Tuning TUNING = new GuidePolicy.Tuning(48, 6, 2000);

    private static Route straight(int fromX, int toX, boolean complete, double endEstimate) {
        List<Cell> cells = new ArrayList<>();
        for (int x = fromX; x <= toX; x++) {
            cells.add(new Cell(x, 65, 0));
        }
        return Route.of(cells, complete, endEstimate);
    }

    private static SearchResult found(Route route) {
        return new SearchResult(route.complete() ? SearchResult.Status.COMPLETE : SearchResult.Status.PARTIAL,
                route, route.length(), 10, 1000);
    }

    private static SearchResult noRoute() {
        return SearchResult.failed(SearchResult.Status.NO_ROUTE, 10, 1000);
    }

    private static Observation at(long now, double x) {
        return new Observation(now, x + 0.5, 65, 0.5, true, false);
    }

    private static Observation at(long now, double x, boolean onFoot) {
        return new Observation(now, x + 0.5, 65, 0.5, onFoot, false);
    }

    /** A policy following {@code route}, with its one search issued and answered at time 0. */
    private static GuidePolicy following(Route route) {
        GuidePolicy p = new GuidePolicy(TUNING);
        SearchOrder first = p.tick(at(0, 0));
        p.onResult(first.generation(), found(route), 0);
        return p;
    }

    @Test
    void firstTickOrdersTheInitialSearch() {
        SearchOrder order = new GuidePolicy(TUNING).tick(at(0, 0));
        Assertions.assertNotNull(order);
        Assertions.assertEquals(Reason.INITIAL, order.reason());
        Assertions.assertEquals(0, order.generation());
        Assertions.assertNull(order.routeEnd());
    }

    @Test
    void onlyOneSearchIsInFlight() {
        GuidePolicy p = new GuidePolicy(TUNING);
        p.tick(at(0, 0));
        Assertions.assertNull(p.tick(at(5000, 0)));
    }

    @Test
    void completeRouteIsFollowedWithoutReplanning() {
        GuidePolicy p = following(straight(0, 100, true, 0));
        Assertions.assertNull(p.tick(at(5000, 10)));
        Assertions.assertNotNull(p.route());
        Assertions.assertEquals(10, p.cursor());
    }

    @Test
    void strayingReplansAfterTheCooldown() {
        GuidePolicy p = following(straight(0, 100, true, 0));
        Assertions.assertNull(p.tick(new Observation(1000, 10.5, 65, 10.5, true, false)));
        SearchOrder order = p.tick(new Observation(2500, 10.5, 65, 10.5, true, false));
        Assertions.assertNotNull(order);
        Assertions.assertEquals(Reason.OFF_ROUTE, order.reason());
    }

    @Test
    void partialRouteIsExtendedNearItsEndTowardThatEnd() {
        GuidePolicy p = following(straight(0, 100, false, 50));
        Assertions.assertNull(p.tick(at(3000, 40)));
        SearchOrder order = p.tick(at(3000, 60));
        Assertions.assertNotNull(order);
        Assertions.assertEquals(Reason.EXTEND, order.reason());
        Assertions.assertEquals(new Cell(100, 65, 0), order.routeEnd());
    }

    @Test
    void blockedRouteReplansWithoutWaitingForTheCooldown() {
        GuidePolicy p = following(straight(0, 100, true, 0));
        Assertions.assertNull(p.tick(new Observation(100, 5.5, 65, 0.5, true, true)));
        SearchOrder order = p.tick(new Observation(300, 5.5, 65, 0.5, true, true));
        Assertions.assertNotNull(order);
        Assertions.assertEquals(Reason.BLOCKED, order.reason());
    }

    @Test
    void notOnFootSuppressesStrayingButNotBlocking() {
        GuidePolicy p = following(straight(0, 100, true, 0));
        Assertions.assertNull(p.tick(new Observation(5000, 10.5, 70, 10.5, false, false)));
        SearchOrder order = p.tick(new Observation(5000, 10.5, 70, 10.5, false, true));
        Assertions.assertNotNull(order);
        Assertions.assertEquals(Reason.BLOCKED, order.reason());
    }

    @Test
    void failureIsAnnouncedOnceAndRetried() {
        GuidePolicy p = new GuidePolicy(TUNING);
        SearchOrder first = p.tick(at(0, 0));
        p.onResult(first.generation(), noRoute(), 0);
        Assertions.assertTrue(p.failed());
        Assertions.assertNull(p.route());
        Assertions.assertTrue(p.takeNoRouteMessage());
        Assertions.assertFalse(p.takeNoRouteMessage());

        Assertions.assertNull(p.tick(at(5000, 0)));
        SearchOrder retry = p.tick(at(10_000, 0));
        Assertions.assertNotNull(retry);
        Assertions.assertEquals(Reason.RETRY, retry.reason());
        p.onResult(retry.generation(), noRoute(), 10_000);
        Assertions.assertFalse(p.takeNoRouteMessage());

        SearchOrder moved = p.tick(at(11_000, 20));
        Assertions.assertNotNull(moved);
        Assertions.assertEquals(Reason.RETRY, moved.reason());
    }

    @Test
    void failedExtensionKeepsTheCurrentRoute() {
        GuidePolicy p = following(straight(0, 100, false, 50));
        SearchOrder order = p.tick(at(3000, 60));
        p.onResult(order.generation(), noRoute(), 3000);
        Assertions.assertNotNull(p.route());
        Assertions.assertFalse(p.failed());
    }

    @Test
    void teleportFarFromTheRouteStartsAgain() {
        GuidePolicy p = following(straight(0, 100, true, 0));
        SearchOrder order = p.tick(at(5000, 500));
        Assertions.assertNotNull(order);
        Assertions.assertEquals(Reason.INITIAL, order.reason());
        Assertions.assertEquals(1, order.generation());
        Assertions.assertNull(p.route());
    }

    @Test
    void resultOfAnEarlierGenerationIsIgnored() {
        GuidePolicy p = new GuidePolicy(TUNING);
        SearchOrder old = p.tick(at(0, 0));
        p.reset();
        Assertions.assertNull(p.tick(at(500, 0)));
        p.onResult(old.generation(), found(straight(0, 10, true, 0)), 500);
        Assertions.assertNull(p.route());
        SearchOrder fresh = p.tick(at(1000, 0));
        Assertions.assertNotNull(fresh);
        Assertions.assertEquals(1, fresh.generation());
    }

    @Test
    void resetStartsAgainWithoutARouteToKeepTo() {
        GuidePolicy p = following(straight(0, 100, false, 50));
        SearchOrder extend = p.tick(at(3000, 60));
        p.onResult(extend.generation(), noRoute(), 3000);
        p.reset();
        SearchOrder order = p.tick(at(4000, 60));
        Assertions.assertNotNull(order);
        Assertions.assertNull(order.routeEnd());
    }

    @Test
    void notOnFootSuppressesInitialSearch() {
        GuidePolicy p = new GuidePolicy(TUNING);
        Assertions.assertNull(p.tick(at(0, 0, false)));
        SearchOrder order = p.tick(at(0, 0, true));
        Assertions.assertNotNull(order);
        Assertions.assertEquals(Reason.INITIAL, order.reason());
    }

    @Test
    void notOnFootSuppressesRetrySearch() {
        GuidePolicy p = new GuidePolicy(TUNING);
        SearchOrder first = p.tick(at(0, 0));
        p.onResult(first.generation(), noRoute(), 0);
        Assertions.assertTrue(p.failed());

        Assertions.assertNull(p.tick(at(10_000, 0, false)));
        SearchOrder retry = p.tick(at(10_000, 0, true));
        Assertions.assertNotNull(retry);
        Assertions.assertEquals(Reason.RETRY, retry.reason());
    }

    @Test
    void failedExtensionIsRetriedTowardTheSameEnd() {
        GuidePolicy p = following(straight(0, 100, false, 50));
        SearchOrder first = p.tick(at(3000, 60));
        p.onResult(first.generation(), noRoute(), 3000);

        SearchOrder second = p.tick(at(5000, 60));
        Assertions.assertNotNull(second);
        Assertions.assertEquals(Reason.EXTEND, second.reason());
        Assertions.assertEquals(new Cell(100, 65, 0), second.routeEnd());
    }

    @Test
    void uncapturedStartWaitsQuietlyThenSearchesAgain() {
        GuidePolicy p = new GuidePolicy(TUNING);
        SearchOrder first = p.tick(at(0, 0));
        p.onResult(first.generation(), SearchResult.failed(SearchResult.Status.UNCAPTURED_START, 0, 1000), 0);
        Assertions.assertFalse(p.failed());
        Assertions.assertFalse(p.takeNoRouteMessage());
        Assertions.assertNull(p.route());
        Assertions.assertNull(p.tick(at(500, 0)));
        SearchOrder again = p.tick(at(1000, 0));
        Assertions.assertNotNull(again);
        Assertions.assertEquals(Reason.INITIAL, again.reason());
    }
}
