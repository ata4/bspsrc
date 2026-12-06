package info.ata4.bspsrc.decompiler.modules.texture;

import info.ata4.bspsrc.lib.struct.DTexData;
import info.ata4.bspsrc.lib.struct.DTexInfo;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NegativeScaleTest {

    /**
     * sp_a2_laser_intro: textureVecs u = (0, -4, 0), lightmapVecs u = (0, 1/16, 0).
     * textures.cpp divides the same axis by the texture scale and by the
     * lightmap scale, so the authored axis is +y with scale -0.25.
     */
    @Test
    void lightmapDirectionDecidesTheAxisSign() {
        DTexInfo texinfo = new DTexInfo();
        texinfo.textureVecsTexels[0][1] = -4f;
        texinfo.textureVecsTexels[1][0] = 4f;
        texinfo.lightmapVecsLuxels[0][1] = 0.0625f;
        texinfo.lightmapVecsLuxels[1][0] = 0.0625f;

        DTexData texdata = new DTexData();
        TextureBuilder.Axes uv = TextureBuilder.buildUV(texinfo, texdata, null, null);

        assertEquals(1, uv.u().axis.y(), 1e-9);
        assertEquals(-0.25, uv.u().tw, 1e-9);
        assertEquals(1, uv.v().axis.x(), 1e-9);
        assertEquals(0.25, uv.v().tw, 1e-9);
    }

    @Test
    void positiveScaleUnchanged() {
        DTexInfo texinfo = new DTexInfo();
        texinfo.textureVecsTexels[0][1] = -4f;
        texinfo.lightmapVecsLuxels[0][1] = -0.0625f;
        texinfo.textureVecsTexels[1][2] = 4f;
        texinfo.lightmapVecsLuxels[1][2] = 0.0625f;

        TextureBuilder.Axes uv = TextureBuilder.buildUV(texinfo, new DTexData(), null, null);

        assertEquals(-1, uv.u().axis.y(), 1e-9);
        assertEquals(0.25, uv.u().tw, 1e-9);
    }
}
