package info.ata4.bspsrc.decompiler.modules.texture;

import info.ata4.bspsrc.lib.vector.Vector3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** sp_a3_00 brush 69 side 7: func_tracktrain "crash_landing_train", origin 2048 -1024 -52.51. */
class ExactTextureTextTest {

    private static final Vector3d ORIGIN = new Vector3d(2048f, -1024f, -52.51f);

    /** The text the fork wrote before; the recompiled BSP stored this row. */
    @Test
    void vbspDividesByMultiplyingWithTheReciprocal() {
        float[] row = TextureAxisText.vbspTextureRow("[0.79330995 0.60881797 0 -17.97412109] 0.24999999", ORIGIN);
        assertEquals(Float.parseFloat("3.1732402"), row[0]);
        assertEquals(Float.parseFloat("2.4352722"), row[1]);
        assertEquals(Float.parseFloat("3987.103"), row[3]);
    }

    @Test
    void writesTextThatRebuildsTheStoredRowsExactly() {
        float[] tex = row("3.17324", "2.435272", "0.0", "3987.1028");
        float[] light = row("0.049581874", "0.038051125", "0.0", "62.29848");
        float[] vTex = row("0.0", "0.0", "-4.0", "768.019");
        float[] vLight = row("0.0", "0.0", "-0.0625", "12.000297");
        TextureAxisText.Written written = TextureAxisText.prepare(
                normalized(tex), normalized(vTex), tex, vTex, light, vLight, 16, ORIGIN, 8, 8);
        assertTrue(written.matched());
        assertTrue(TextureAxisText.matchesWrittenExactly(written.uText(), tex, ORIGIN), written.uText());
        assertTrue(TextureAxisText.matchesLightmapExactly(written.uText(), light, 16, ORIGIN), written.uText());
        assertTrue(TextureAxisText.matchesWrittenExactly(written.vText(), vTex, ORIGIN), written.vText());
    }

    private static TextureAxis normalized(float[] row) {
        var raw = new Vector3d(row[0], row[1], row[2]);
        double length = raw.length();
        return new TextureAxis(raw.scalar(1.0 / length), row[3], 1.0 / length);
    }

    private static float[] row(String x, String y, String z, String shift) {
        return new float[] {
                Float.parseFloat(x), Float.parseFloat(y), Float.parseFloat(z), Float.parseFloat(shift)
        };
    }
}
