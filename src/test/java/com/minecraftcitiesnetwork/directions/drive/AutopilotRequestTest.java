package com.minecraftcitiesnetwork.directions.drive;

import com.minecraftcitiesnetwork.directions.drive.AutopilotRequest.Step;
import com.minecraftcitiesnetwork.directions.drive.DriveAutopilot.Refusal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AutopilotRequestTest {
    private final AutopilotRequest request = new AutopilotRequest();

    @Test
    void itStartsAtOnceWhenItCan() {
        assertEquals(new Step.Start(), request.next(null, false));
    }

    @Test
    void itWaitsForTheRoadAndThenForTheKeysSayingEachThingOnce() {
        assertEquals(new Step.Say("off-road"), request.next(Refusal.OFF_ROAD, true));
        assertEquals(new Step.Wait(), request.next(Refusal.OFF_ROAD, true));
        assertEquals(new Step.Say("wrong-way"), request.next(Refusal.WRONG_WAY, true));
        assertEquals(new Step.Wait(), request.next(Refusal.OFF_ROAD, true));
        assertEquals(new Step.Say("let-go"), request.next(null, true));
        assertEquals(new Step.Wait(), request.next(null, true));
        assertEquals(new Step.Start(), request.next(null, false));
    }

    @ParameterizedTest
    @EnumSource(value = Refusal.class, names = {"NO_ROUTE", "OFF_ROAD", "WRONG_WAY"}, mode = EnumSource.Mode.EXCLUDE)
    void whatDrivingOnCannotChangeEndsIt(Refusal refusal) {
        assertEquals(new Step.Refuse(refusal), request.next(refusal, false));
    }
}
