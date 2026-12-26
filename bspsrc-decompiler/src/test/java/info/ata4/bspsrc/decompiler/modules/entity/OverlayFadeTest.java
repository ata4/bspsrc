package info.ata4.bspsrc.decompiler.modules.entity;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The overlay fade lump stores squared distances; vbsp squares the key value again. */
class OverlayFadeTest {

    @Test
    void writesTheDistanceThatVbspSquaresBackToTheLumpValue() {
        // mp_coop_paint_longjump_intro: 2500 and 3000 units
        assertEquals(2500f, EntitySource.unsquareFadeDist(6250000f));
        assertEquals(3000f, EntitySource.unsquareFadeDist(9000000f));
        for (float d : new float[] {1f, 123.456f, 777.7f, 1234.5677f, 4096.1f}) {
            float squared = d * d;
            float written = EntitySource.unsquareFadeDist(squared);
            assertEquals(squared, written * written, "distance " + d);
        }
    }

    @Test
    void keepsZeroAndNegativeAsTheyAre() {
        assertEquals(0f, EntitySource.unsquareFadeDist(0f));
        assertEquals(-1f, EntitySource.unsquareFadeDist(-1f));
    }
}
