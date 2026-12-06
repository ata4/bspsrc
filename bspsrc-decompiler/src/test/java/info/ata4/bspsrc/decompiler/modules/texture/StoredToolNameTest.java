package info.ata4.bspsrc.decompiler.modules.texture;

import info.ata4.bspsrc.lib.app.SourceAppId;
import info.ata4.bspsrc.lib.struct.BrushFlag;
import info.ata4.bspsrc.lib.struct.SurfaceFlag;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class StoredToolNameTest {

    private static final ToolTextureMatcher MATCHER = ToolTextureMatcher.forAppId(SourceAppId.PORTAL_2);
    private static final ToolTextureMatcher L4D2 = ToolTextureMatcher.forAppId(SourceAppId.LEFT_4_DEAD_2);

    @Test
    void storedToolsNameIsKeptOnNonClipBrush() {
        assertNull(TextureBuilder.fixToolTexture("tools/toolsnodraw_portal", false, false,
                Set.of(BrushFlag.CONTENTS_SOLID),
                Set.of(SurfaceFlag.SURF_NODRAW, SurfaceFlag.SURF_NOLIGHT), MATCHER));
    }

    @Test
    void clipBrushStillGoesThroughMatcher() {
        // vbsp shares one texinfo across world clip brushes (map.cpp), so the
        // stored name is not evidence; the matcher picks from contents.
        assertNotNull(TextureBuilder.fixToolTexture("tools/toolsnodraw", false, false,
                Set.of(BrushFlag.CONTENTS_PLAYERCLIP, BrushFlag.CONTENTS_MONSTERCLIP),
                Set.of(SurfaceFlag.SURF_NODRAW, SurfaceFlag.SURF_NOLIGHT), MATCHER));
    }

    @Test
    void solidNodrawStaysNodraw() {
        // %compilenodraw adds no contents. map.cpp then adds CONTENTS_SOLID.
        assertNull(TextureBuilder.fixToolTexture("tools/toolsnodraw", false, false,
                Set.of(BrushFlag.CONTENTS_SOLID),
                Set.of(SurfaceFlag.SURF_NODRAW, SurfaceFlag.SURF_NOLIGHT), MATCHER));
    }

    @Test
    void opaqueDetailNodrawBecomesBlockLight() {
        // tools/toolsblocklight is %compileNonsolid %compileDetail %compileNodraw.
        // CompactTexinfos leaves the shared nodraw texinfo on that brush.
        // tools/toolsnodraw would compile back to CONTENTS_SOLID.
        assertEquals(ToolTexture.BLOCKLIGHT, TextureBuilder.fixToolTexture("tools/toolsnodraw", false, false,
                Set.of(BrushFlag.CONTENTS_OPAQUE, BrushFlag.CONTENTS_DETAIL),
                Set.of(SurfaceFlag.SURF_NODRAW, SurfaceFlag.SURF_NOLIGHT), MATCHER));
    }

    @Test
    void blockLosDetailNodrawBecomesBlockLos() {
        assertEquals(ToolTexture.BLOCKLOS, TextureBuilder.fixToolTexture("tools/toolsnodraw", false, false,
                Set.of(BrushFlag.CONTENTS_BLOCKLOS, BrushFlag.CONTENTS_DETAIL),
                Set.of(SurfaceFlag.SURF_NODRAW, SurfaceFlag.SURF_NOLIGHT), MATCHER));
    }

    @Test
    void storedBlockLightStays() {
        assertNull(TextureBuilder.fixToolTexture("tools/toolsblocklight", false, false,
                Set.of(BrushFlag.CONTENTS_OPAQUE, BrushFlag.CONTENTS_DETAIL),
                Set.of(SurfaceFlag.SURF_NODRAW, SurfaceFlag.SURF_NOLIGHT), MATCHER));
    }

    @Test
    void l4d2UsesTheSameBlockLightAndBlockLosNames() {
        assertEquals(ToolTexture.BLOCKLIGHT, TextureBuilder.fixToolTexture("tools/toolsnodraw", false, false,
                Set.of(BrushFlag.CONTENTS_OPAQUE, BrushFlag.CONTENTS_DETAIL),
                Set.of(SurfaceFlag.SURF_NODRAW, SurfaceFlag.SURF_NOLIGHT), L4D2));
        assertEquals(ToolTexture.BLOCKLOS, TextureBuilder.fixToolTexture("tools/toolsnodraw", false, false,
                Set.of(BrushFlag.CONTENTS_BLOCKLOS, BrushFlag.CONTENTS_DETAIL),
                Set.of(SurfaceFlag.SURF_NODRAW, SurfaceFlag.SURF_NOLIGHT), L4D2));
    }
}
