package info.ata4.bspsrc.decompiler.modules.texture;

import info.ata4.bspsrc.lib.vector.Vector3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextureAxisTextTest {

    @Test
    void quarterScaleNeedsMoreThanFourDecimals() {
        // textureVecs u = (0.9701, -3.8806), scale about 0.25. Four decimals
        // become (0.2425, -0.9701) / 0.25 = (0.97, -3.8804).
        Axis built = axis(0.9701f, -3.8806f, 0f, 7.8731f);
        Axis other = axis(0f, 0f, 1f, 6f);
        String four = TextureAxisText.format(built.axis(), 4, 4);
        assertFalse(TextureAxisText.matchesWritten(four, built.row(), null));

        TextureAxisText.Written written = TextureAxisText.prepare(
                built.axis(), other.axis(), built.row(), other.row(), null, 4, 4);
        assertTrue(written.matched());
        assertTrue(TextureAxisText.matchesWritten(written.uText(), built.row(), null));
        assertTrue(TextureAxisText.matchesWritten(written.vText(), other.row(), null));
    }

    @Test
    void oneThirdScaleRoundTrips() {
        Axis built = axis(3f, 0f, 0f, 1.5f);
        Axis other = axis(0f, 3f, 0f, -2f);
        String four = TextureAxisText.format(built.axis(), 4, 4);
        assertFalse(TextureAxisText.matchesWritten(four, built.row(), null));

        TextureAxisText.Written written = TextureAxisText.prepare(
                built.axis(), other.axis(), built.row(), other.row(), null, 4, 4);
        assertTrue(written.matched());
        assertTrue(TextureAxisText.matchesWritten(written.uText(), built.row(), null));
        assertTrue(TextureAxisText.matchesWritten(written.vText(), other.row(), null));
    }

    @Test
    void lightmapShiftFollowsTheStoredScale() {
        // 1/length is 0.24999993. Written that way, (scale/16)*43.6256 falls
        // just below 0.68165 and snaps to 0.6816. The stored scale is 0.25,
        // and that product is 0.68165, which snaps to 0.6817.
        float[] tex = row("0.725028", "-0.725028", "3.866352", "43.6256");
        float[] light = row("0.011328562", "-0.011328562", "0.06041175", "0.68165");
        Axis built = fromRow(tex);
        Axis other = axis(0f, 0f, 1f, 6f);
        String eight = TextureAxisText.format(built.axis(), 8, 8);
        assertTrue(TextureAxisText.matchesWritten(eight, tex, null));
        assertFalse(TextureAxisText.matchesLightmap(eight, light, 16, null));

        TextureAxisText.Written written = TextureAxisText.prepare(
                built.axis(), other.axis(), tex, other.row(), light, null, 16, null, 8, 8);
        assertTrue(written.matched());
        assertTrue(TextureAxisText.matchesWritten(written.uText(), tex, null));
        assertTrue(TextureAxisText.matchesLightmap(written.uText(), light, 16, null));
    }

    @Test
    void originIsAddedBackTheWayVbspDoes() {
        Axis built = axis(1f, 0f, 0f, 10f);
        Vector3d origin = new Vector3d(16, 0, 0);
        float writtenShift = 10f - 16f * 1f;
        TextureAxis placed = new TextureAxis(built.axis().axis, writtenShift, built.axis().tw);
        String text = TextureAxisText.format(placed, 8, 8);
        assertTrue(TextureAxisText.matchesWritten(text, built.row(), origin));
    }

    private static Axis axis(float x, float y, float z, float shift) {
        return fromRow(new float[] {x, y, z, shift});
    }

    private static Axis fromRow(float[] row) {
        var raw = new Vector3d(row[0], row[1], row[2]);
        double length = raw.length();
        double scale = 1.0 / length;
        return new Axis(new TextureAxis(raw.scalar(scale), row[3], scale), row);
    }

    private static float[] row(String x, String y, String z, String shift) {
        return new float[] {
                Float.parseFloat(x), Float.parseFloat(y), Float.parseFloat(z), Float.parseFloat(shift)
        };
    }

    private record Axis(TextureAxis axis, float[] row) {
    }
}
