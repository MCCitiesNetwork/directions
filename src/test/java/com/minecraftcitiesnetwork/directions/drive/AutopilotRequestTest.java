package com.minecraftcitiesnetwork.directions.drive;

import com.minecraftcitiesnetwork.directions.drive.AutopilotRequest.Step;
import com.minecraftcitiesnetwork.directions.drive.DriveAutopilot.Refusal;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class AutopilotRequestTest {
    private final AutopilotRequest request = new AutopilotRequest();

    @Test
    void itStartsAtOnceWhenItCan() {
        Assertions.assertEquals(new Step.Start(), request.next(null, false));
    }

    @Test
    void itWaitsForTheRoadAndThenForTheKeysSayingEachThingOnce() {
        Assertions.assertEquals(new Step.Say(AutopilotRequest.Waiting.FOR_ROAD), request.next(Refusal.OFF_ROAD, true));
        Assertions.assertEquals(new Step.Wait(), request.next(Refusal.OFF_ROAD, true));
        Assertions.assertEquals(new Step.Wait(), request.next(Refusal.OFF_ROAD, true));
        Assertions.assertEquals(new Step.Say(AutopilotRequest.Waiting.FOR_KEYS), request.next(null, true));
        Assertions.assertEquals(new Step.Wait(), request.next(null, true));
        Assertions.assertEquals(new Step.Start(), request.next(null, false));
    }

    @ParameterizedTest
    @EnumSource(value = Refusal.class, names = {"NO_ROUTE", "OFF_ROAD"}, mode = EnumSource.Mode.EXCLUDE)
    void whatDrivingOnCannotChangeEndsIt(Refusal refusal) {
        Assertions.assertEquals(new Step.Refuse(refusal), request.next(refusal, false));
    }
}
