package info.ata4.bspsrc.decompiler.modules.texture;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class OccluderToolTextureTest {

    @Test
    void survivingToolsNameIsKept() {
        assertNull(fix("TOOLS/TOOLSTRIGGER", true));
        assertNull(fix("tools/toolsoccluder", true));
    }

    @Test
    void missingToolsNameBecomesOccluderOrNodraw() {
        assertEquals(ToolTexture.OCCLUDER, fix("dev/dev_measuregeneric01", true));
        assertEquals(ToolTexture.NODRAW, fix(null, false));
    }

    private static String fix(String name, boolean occluderSide) {
        return TextureBuilder.fixToolTexture(name, true, occluderSide, Set.of(), Set.of(), null);
    }
}
