package io.github.nidaba.skyforge.neoforge1211;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

final class SkyforgeSpineDrainageTest {
    @Test
    void reverseRoutesCrossFlatsButRejectUphillGapsLargeStepsAndThinShells() {
        var survey = new SkyforgeSpineDrainage();
        int[] after = {20, 21, 21, 23, 22, 25};
        for (int i = 0; i < after.length; i++) {
            survey.add(new SkyforgeSpineDrainage.Point(i - 2, 0),
                    new SkyforgeSpineDrainage.Bed(63, 20 + i, after[i], i == 0, i != 3));
        }
        survey.add(new SkyforgeSpineDrainage.Point(-2, 1),
                new SkyforgeSpineDrainage.Bed(63, 23, 23, false, true));
        survey.add(new SkyforgeSpineDrainage.Point(-2, -1),
                new SkyforgeSpineDrainage.Bed(66, 21, 21, false, true));
        survey.add(new SkyforgeSpineDrainage.Point(5, 0),
                new SkyforgeSpineDrainage.Bed(63, 21, 21, false, true));
        var result = survey.report();
        assertEquals(7, result.get("member3DrainConnected"));
        assertEquals(6, result.get("member3DrainBefore"));
        assertEquals(4, result.get("member3DrainAfter"));
        assertEquals(3, result.get("member3DrainSupported"));
        assertEquals(2, result.get("member3DrainSupportedSteps"));
        assertEquals(1, result.get("member3DrainSupportedDrop"));
    }

    @Test
    void lipMayEndAChannelButCannotBridgeAnInteriorHole() {
        var survey = new SkyforgeSpineDrainage();
        for (int i = 0; i < 7; i++) {
            survey.add(new SkyforgeSpineDrainage.Point(i, 0),
                    new SkyforgeSpineDrainage.Bed(63, i, i, i == 0, i >= 2 && i != 4));
        }
        var result = survey.report();
        assertEquals(0, result.get("member3DrainLipOne"));
        assertEquals(2, result.get("member3DrainLipTwo"));
        assertEquals(2, result.get("member3DrainLipFour"));
        assertEquals(2, result.get("member3DrainLipTwoLipLength"));
    }

    @Test
    void surveyBoundaryIsNotAnOutlet() {
        var survey = new SkyforgeSpineDrainage();
        survey.add(new SkyforgeSpineDrainage.Point(15, 15),
                new SkyforgeSpineDrainage.Bed(60, 220, 220, false, true));
        assertEquals(0, survey.report().get("member3DrainConnected"));
    }
}
