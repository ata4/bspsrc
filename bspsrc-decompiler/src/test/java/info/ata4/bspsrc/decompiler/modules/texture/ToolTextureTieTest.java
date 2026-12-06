package info.ata4.bspsrc.decompiler.modules.texture;

import info.ata4.bspsrc.decompiler.modules.texture.tooltextures.ToolTextureDefinition;
import info.ata4.bspsrc.lib.struct.SurfaceFlag;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ToolTextureTieTest {

    @Test
    void nodrawLosesAnEqualScoreTie() {
        ToolTextureMatcher matcher = new ToolTextureMatcher(Map.of(
                ToolTexture.NODRAW, flags(SurfaceFlag.SURF_NODRAW, SurfaceFlag.SURF_NOLIGHT),
                ToolTexture.TRIGGER, flags(SurfaceFlag.SURF_NODRAW, SurfaceFlag.SURF_TRIGGER)
        ), false);

        Set<SurfaceFlag> both = EnumSet.of(
                SurfaceFlag.SURF_NODRAW,
                SurfaceFlag.SURF_NOLIGHT,
                SurfaceFlag.SURF_TRIGGER
        );
        assertEquals(Optional.of(ToolTexture.TRIGGER), matcher.fixToolTexture(null, Set.of(), both));

        Set<SurfaceFlag> nodrawOnly = EnumSet.of(SurfaceFlag.SURF_NODRAW, SurfaceFlag.SURF_NOLIGHT);
        assertEquals(Optional.of(ToolTexture.NODRAW), matcher.fixToolTexture(null, Set.of(), nodrawOnly));
    }

    @Test
    void equalScoresUseNameOrderInsteadOfMapIteration() {
        ToolTextureDefinition alpha = flags(SurfaceFlag.SURF_NODRAW, SurfaceFlag.SURF_HINT);
        ToolTextureDefinition zebra = flags(SurfaceFlag.SURF_NODRAW, SurfaceFlag.SURF_SKIP);
        Set<SurfaceFlag> both = EnumSet.of(
                SurfaceFlag.SURF_NODRAW,
                SurfaceFlag.SURF_NOLIGHT,
                SurfaceFlag.SURF_HINT,
                SurfaceFlag.SURF_SKIP
        );

        var alphaFirst = new LinkedHashMap<String, ToolTextureDefinition>();
        alphaFirst.put("tools/toolsalpha", alpha);
        alphaFirst.put("tools/toolszebra", zebra);
        var zebraFirst = new LinkedHashMap<String, ToolTextureDefinition>();
        zebraFirst.put("tools/toolszebra", zebra);
        zebraFirst.put("tools/toolsalpha", alpha);

        assertEquals(
                Optional.of("tools/toolsalpha"),
                new ToolTextureMatcher(alphaFirst, false).fixToolTexture(null, Set.of(), both)
        );
        assertEquals(
                Optional.of("tools/toolsalpha"),
                new ToolTextureMatcher(zebraFirst, false).fixToolTexture(null, Set.of(), both)
        );
    }

    private static ToolTextureDefinition flags(SurfaceFlag... required) {
        return new ToolTextureDefinition.Builder().setRequiredFlags(required).build();
    }
}
