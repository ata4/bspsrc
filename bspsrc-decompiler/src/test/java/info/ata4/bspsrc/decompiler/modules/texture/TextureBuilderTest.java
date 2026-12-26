package info.ata4.bspsrc.decompiler.modules.texture;

import info.ata4.bspsrc.lib.struct.DTexData;
import info.ata4.bspsrc.lib.struct.DTexInfo;
import info.ata4.bspsrc.lib.vector.Vector3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextureBuilderTest {

    @Test
    void shiftStaysUnroundedAndIsNotWrappedByTextureSize() {
        DTexInfo texinfo = new DTexInfo();
        texinfo.textureVecsTexels[0][0] = 0.25f;
        texinfo.textureVecsTexels[0][3] = 40f;
        texinfo.textureVecsTexels[1][1] = 0.5f;
        texinfo.textureVecsTexels[1][3] = 7.25f;

        DTexData texdata = new DTexData();
        texdata.width = 32;
        texdata.height = 32;

        TextureBuilder.Axes uv = TextureBuilder.buildUV(texinfo, texdata, null, null);

        assertEquals(4, uv.u().tw, 1e-9);
        assertEquals(2, uv.v().tw, 1e-9);
        assertEquals(40, uv.u().shift, 0);
        assertEquals(7.25, uv.v().shift, 1e-6);
        assertEquals(1, uv.u().axis.x(), 1e-9);
    }

    @Test
    void skewedAxesAreKept() {
        DTexInfo texinfo = new DTexInfo();
        texinfo.textureVecsTexels[0][0] = 1f;
        texinfo.textureVecsTexels[1][2] = 1f;
        // u × v = (0, -1, 0), so the absolute dot with a Z normal is 0.
        assertTrue(TextureBuilder.isPerpendicular(
                new Vector3d(1, 0, 0),
                new Vector3d(0, 0, 1),
                new Vector3d(0, 0, 1)
        ));

        DTexData texdata = new DTexData();
        texdata.width = 32;
        texdata.height = 32;
        Texture texture = TextureBuilder.buildFromTexinfo(
                texinfo,
                texdata,
                "dev/test",
                null,
                null,
                new Vector3d(0, 0, 1)
        );

        assertEquals(1, texture.u.axis.x(), 1e-9);
        assertEquals(0, texture.u.axis.z(), 1e-9);
        assertEquals(1, texture.v.axis.z(), 1e-9);
        assertEquals(0, texture.v.axis.x(), 1e-9);
    }

    @Test
    void clearedAxisUsesTheAxialDefault() {
        DTexInfo texinfo = new DTexInfo();
        texinfo.textureVecsTexels[1][1] = 1f;

        Texture texture = TextureBuilder.buildFromTexinfo(
                texinfo,
                new DTexData(),
                "dev/test",
                null,
                null,
                new Vector3d(0, 0, 1)
        );

        assertEquals(0.25, texture.u.tw, 0);
        assertEquals(0.25, texture.v.tw, 0);
    }

    @Test
    void lightmapScaleUsesTheUAxis() {
        DTexInfo texinfo = new DTexInfo();
        texinfo.lightmapVecsLuxels[0][0] = 0.25f;
        texinfo.lightmapVecsLuxels[1][1] = 0.5f;

        assertEquals(4, TextureBuilder.buildLightmapScale(texinfo));
    }
}
