package info.ata4.bspsrc.decompiler.modules.geom;

import info.ata4.bspsrc.lib.struct.DFace;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Index of {@code LUMP_FACEIDS}. vbsp stores {@code side->id} truncated to
 * 16 bits on every emitted fragment of that side. Displacement faces keep
 * their id for the displacement side only, because the brush lump side is
 * not the side vbsp emits.
 */
public final class HammerFaceIds {

    private static final HammerFaceIds EMPTY = new HammerFaceIds(Map.of(), Map.of(), new int[0]);

    private final Map<Integer, Integer> byOrigFace;
    private final Map<Integer, Integer> dispByOrigFace;
    private final int[] byFace;

    private HammerFaceIds(
            Map<Integer, Integer> byOrigFace,
            Map<Integer, Integer> dispByOrigFace,
            int[] byFace
    ) {
        this.byOrigFace = byOrigFace;
        this.dispByOrigFace = dispByOrigFace;
        this.byFace = byFace;
    }

    public static HammerFaceIds index(List<Integer> faceIds, List<? extends DFace> faces) {
        if (faceIds == null || faces == null || faceIds.size() != faces.size()) {
            return EMPTY;
        }

        int[] byFace = new int[faces.size()];
        Map<Integer, Integer> byOrigFace = new HashMap<>();
        Map<Integer, Integer> dispByOrigFace = new HashMap<>();
        Set<Integer> conflict = new HashSet<>();
        Set<Integer> dispConflict = new HashSet<>();
        for (int i = 0; i < faces.size(); i++) {
            int id = faceIds.get(i) & 0xFFFF;
            byFace[i] = id;
            DFace face = faces.get(i);
            if (face.origFace < 0) {
                continue;
            }
            if (face.dispInfo >= 0) {
                agree(dispByOrigFace, dispConflict, face.origFace, id);
            } else {
                agree(byOrigFace, conflict, face.origFace, id);
            }
        }
        return new HammerFaceIds(byOrigFace, dispByOrigFace, byFace);
    }

    private static void agree(Map<Integer, Integer> agreed, Set<Integer> conflict, int origFace, int id) {
        if (conflict.contains(origFace)) {
            return;
        }
        Integer previous = agreed.get(origFace);
        if (previous == null) {
            agreed.put(origFace, id);
        } else if (previous != id) {
            agreed.remove(origFace);
            conflict.add(origFace);
        }
    }

    /** Shared id of the non-displacement fragments, or -1. */
    public int idForOrigFace(int origFace) {
        return byOrigFace.getOrDefault(origFace, -1);
    }

    /** Shared id of the displacement fragments, or -1. */
    public int idForDispOrigFace(int origFace) {
        return dispByOrigFace.getOrDefault(origFace, -1);
    }

    /** Id stored on one final face, or -1. */
    public int idForFace(int face) {
        if (face < 0 || face >= byFace.length) {
            return -1;
        }
        return byFace[face];
    }
}
