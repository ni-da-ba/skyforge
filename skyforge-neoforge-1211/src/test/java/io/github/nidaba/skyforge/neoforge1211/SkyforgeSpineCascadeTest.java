package io.github.nidaba.skyforge.neoforge1211;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

final class SkyforgeSpineCascadeTest {
    @Test
    void lipReconstructsAConnectedDropWithReceivingWaterAndNoVoidTail() {
        var lip = new BlockPos(1161, 186, 57);
        var cells = new SkyforgeSpineCascade(lip).water();
        assertEquals(false, cells.get(lip));
        for (int i = 0; i < 4; i++) assertEquals(true, cells.get(lip.south().below(i)));
        assertEquals(false, cells.get(lip.south().below(4)));
        assertEquals(false, cells.get(lip.south().below(5)));
        assertEquals(false, cells.containsKey(lip.south().below(6)));
        assertEquals(cells, new SkyforgeSpineCascade(BlockPos.of(lip.asLong())).water());
        assertThrows(IllegalArgumentException.class, () -> new SkyforgeSpineCascade(lip.south(9)));
    }
}
