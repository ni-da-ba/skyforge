package io.github.nidaba.skyforge.neoforge1211;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Optional;
import org.junit.jupiter.api.Test;

final class SkyforgeSurfaceHeightAuditTest {
    @Test
    void separatesHeightDisagreementFromBiomeMismatchAndMissingClaims() {
        var audit = new SkyforgeSurfaceHeightAudit();
        audit.observe(100, Optional.of(91), false);
        audit.observe(95, Optional.of(91), true);
        audit.observe(-20, Optional.of(-17), true);
        audit.observe(0, Optional.of(0), false);
        audit.observe(400, Optional.empty(), false);

        var result = audit.evidence("forest");
        assertEquals(5, result.get("forestSurfaceBiomeSamples"));
        assertEquals(2, result.get("forestSurfaceBiomeMatches"));
        assertEquals(3, result.get("forestSurfaceBiomeMismatches"));
        assertEquals(2, result.get("forestSurfaceBiomeRaisedSamples"));
        assertEquals(1, result.get("forestSurfaceBiomeRaisedMismatches"));
        assertEquals(0, result.get("forestSurfaceBiomeLoweredMismatches"));
        assertEquals(1, result.get("forestSurfaceBiomeAlignedMismatches"));
        assertEquals(1, result.get("forestSurfaceBiomeUnclaimedMismatches"));
        assertEquals(9, result.get("forestSurfaceBiomeMaxRise"));
        assertEquals(3, result.get("forestSurfaceBiomeMaxCut"));
    }
}
