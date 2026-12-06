package info.ata4.bspsrc.decompiler.modules.geom;

import info.ata4.bspsrc.lib.struct.DFace;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HammerFaceIdsTest {

    @Test
    void fragmentsOfOneSideShareItsId() {
        HammerFaceIds ids = HammerFaceIds.index(
                List.of(900, 900, 12),
                List.of(face(3, -1), face(3, -1), face(4, -1)));

        assertEquals(900, ids.idForOrigFace(3));
        assertEquals(12, ids.idForOrigFace(4));
        assertEquals(900, ids.idForFace(0));
        assertEquals(12, ids.idForFace(2));
    }

    @Test
    void disagreeingFragmentsAreNotRestored() {
        HammerFaceIds ids = HammerFaceIds.index(
                List.of(1, 2),
                List.of(face(7, -1), face(7, -1)));

        assertEquals(-1, ids.idForOrigFace(7));
    }

    @Test
    void displacementIdStaysOffTheBrushSide() {
        HammerFaceIds ids = HammerFaceIds.index(
                List.of(40, 41),
                List.of(face(2, 0), face(2, -1)));

        assertEquals(41, ids.idForOrigFace(2));
        assertEquals(40, ids.idForDispOrigFace(2));
        assertEquals(40, ids.idForFace(0));
    }

    @Test
    void zeroIsARealIdAndAMissingLumpRestoresNothing() {
        HammerFaceIds zeros = HammerFaceIds.index(List.of(0), List.of(face(1, -1)));
        assertEquals(0, zeros.idForOrigFace(1));
        assertEquals(0, zeros.idForFace(0));

        HammerFaceIds missing = HammerFaceIds.index(List.of(), List.of(face(1, -1)));
        assertEquals(-1, missing.idForOrigFace(1));
        assertEquals(-1, missing.idForFace(0));
        assertEquals(-1, HammerFaceIds.index(null, List.of(face(1, -1))).idForFace(0));
    }

    private static DFace face(int origFace, int dispInfo) {
        DFace face = new DFace();
        face.origFace = origFace;
        face.dispInfo = dispInfo;
        return face;
    }
}
