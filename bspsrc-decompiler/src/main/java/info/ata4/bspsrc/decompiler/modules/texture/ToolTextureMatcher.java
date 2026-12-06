package info.ata4.bspsrc.decompiler.modules.texture;

import info.ata4.bspsrc.decompiler.modules.texture.tooltextures.ToolTextureDefinition;
import info.ata4.bspsrc.decompiler.modules.texture.tooltextures.ToolTextureSet;
import info.ata4.bspsrc.lib.app.SourceAppId;
import info.ata4.bspsrc.lib.struct.BrushFlag;
import info.ata4.bspsrc.lib.struct.SurfaceFlag;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static info.ata4.bspsrc.common.util.StringUtil.equalsIgnoreCase;
import static java.util.Objects.requireNonNull;

/// Class for reversing texture names to their original tooltexture names/surface flags/brush flags.
///
/// In the vbsp optimizing process, every brushside that points to a texinfo, that is **not** referenced by any
/// face, will be changed to point to an already referenced texinfo. This is probably done to save space in the
/// texinfo lump.
///
/// This has the effect that all brushsides, that don't create a visible face, have their textures messed up.
/// Especially tooltextures are affected by this, as they are invisible and consequently don't generate any faces.
///
/// This class uses the surface property and surface/brush flags to reverse the original texture names. This is
/// achieved, by having a set of all possible textures mapped to what brush/surface flags they're required/forbidden to
/// have + which surface flag the require.
///
/// While surface/brush flags can be directly retrieved, the surface property is not directly saved in the bsp, but
/// rather has to be looked up through its texture/material. Remembering that the texture name changes makes this seem
/// useless. However, the algorithm for optimizing texinfos can only choose different textures with the **same surface
/// property**, enabling us to directly lookup the surface property by the texture name, even if the texture name
/// isn't the one originally used on the brush side.
///
/// @see <a href="https://github.com/ValveSoftware/source-sdk-2013/blob/0d8dceea4310fde5706b3ce1c70609d72a38efdf/sp/src/utils/vbsp/writebsp.cpp#L768">
///     https://github.com/ValveSoftware/source-sdk-2013/blob/0d8dceea4310fde5706b3ce1c70609d72a38efdf/sp/src/utils/vbsp/writebsp.cpp#L768</a>
/// @see <a href="https://github.com/ValveSoftware/source-sdk-2013/blob/0d8dceea4310fde5706b3ce1c70609d72a38efdf/sp/src/utils/vbsp/writebsp.cpp#L676">
///     https://github.com/ValveSoftware/source-sdk-2013/blob/0d8dceea4310fde5706b3ce1c70609d72a38efdf/sp/src/utils/vbsp/writebsp.cpp#L676</a>
public class ToolTextureMatcher {

    private final Map<String, ToolTextureDefinition> toolTextureDefinitions;
    
    /// Most games special case sides with [BrushFlag#CONTENTS_MONSTERCLIP] or [BrushFlag#CONTENTS_PLAYERCLIP] to all
    /// share the same texinfo, disregarding if they actually share surface flags or surface property. In games like
    /// these we therefore can't rely on the surface flags and surface property for brushes with 
    /// [BrushFlag#CONTENTS_MONSTERCLIP] or [BrushFlag#CONTENTS_PLAYERCLIP].
    /// This boolean should be set to true if these restrictions should apply when fixing textures.
    /// 
    /// [Relevant source engine code.](https://github.com/ValveSoftware/source-sdk-2013/blob/11a677c349b149b2f77184dc903e6bb17f8df69b/src/utils/vbsp/map.cpp#L3041-L3061)
    private final boolean clipOptimization;

    public ToolTextureMatcher(
            Map<String, ToolTextureDefinition> toolTextureDefinitions,
            boolean clipOptimization
    ) {
        this.toolTextureDefinitions = Map.copyOf(toolTextureDefinitions);
        this.clipOptimization = clipOptimization;
    }

    public static ToolTextureMatcher forAppId(int appId) {
        return new ToolTextureMatcher(
                ToolTextureSet.forGame(appId),
                switch (appId) {
                    case SourceAppId.COUNTER_STRIKE_GO, SourceAppId.GARRYS_MOD -> false;
                    default -> true;
                }
        );
    }

    /// Tries to make the best guess, which texture name the specified surface property, brush/surface flags represent.
    ///
    /// @param originalTextureName the original texture name or null if unknown
    /// @param brushFlags a set of [BrushFlag]s
    /// @param surfFlags a set of [SurfaceFlag]s or null if unknown
    ///
    /// @return an empty optional if no texture name could be found or the best guess
    public Optional<String> fixToolTexture(
            String originalTextureName,
            Set<BrushFlag> brushFlags,
            Set<SurfaceFlag> surfFlags
    ) {
        requireNonNull(brushFlags);
        
        var isClip = brushFlags.contains(BrushFlag.CONTENTS_PLAYERCLIP) || brushFlags.contains(BrushFlag.CONTENTS_MONSTERCLIP);

        boolean ignoreSurfaceFlags = surfFlags == null;
        List<Map.Entry<String, ToolTextureDefinition>> candidates = toolTextureDefinitions.entrySet().stream()
                .filter(ttEntry -> (isClip && clipOptimization) || matchesSurfaceProperty(ttEntry.getValue(), originalTextureName))
                .filter(ttEntry -> matchesRequirements(ttEntry.getValue().getBrushFlagsRequirements(), brushFlags))
                .filter(ttEntry -> (isClip && clipOptimization) || matchesRequirements(ttEntry.getValue().getSurfaceFlagsRequirements(), surfFlags))
                .toList();

        int bestScore = candidates.stream()
                .mapToInt(entry -> ttDefinitionScore(entry, ignoreSurfaceFlags))
                .max()
                .orElse(0);
        // A score of 0 matched nothing.
        if (bestScore <= 0)
            return Optional.empty();

        List<String> tied = candidates.stream()
                .filter(entry -> ttDefinitionScore(entry, ignoreSurfaceFlags) == bestScore)
                .map(Map.Entry::getKey)
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();

        // Nodraw's flags are a subset of hint, skip and trigger. When the scores
        // are equal, nodraw must not win that tie. The remaining tie is the
        // case-insensitive name order. Map.copyOf iteration order is not stable
        // across JVM launches, so it cannot decide the winner.
        for (String name : tied) {
            if (!isNodraw(name))
                return Optional.of(name);
        }
        return Optional.of(tied.get(0));
    }

    /// A stored tools/ name survives CompactTexinfos only next to texinfos with
    /// the same flags and surface property, but brush contents come from the
    /// author's material. A name whose definition contradicts the brush
    /// contents or surface flags was merged from another tool texture
    /// (tools/toolsplayerclip on a CONTENTS_OPAQUE brush). Nodraw's flags are
    /// a subset of toolsblocklight and toolsblock_los, so a nodraw name on an
    /// OPAQUE|DETAIL or BLOCKLOS|DETAIL brush is the same merge: keeping it
    /// recompiles the brush as SOLID. Names without a definition in this
    /// game's set cannot be checked and count as consistent.
    public boolean isConsistent(String textureName, Set<BrushFlag> brushFlags, Set<SurfaceFlag> surfFlags) {
        if (textureName == null)
            return false;
        ToolTextureDefinition definition = definitionFor(textureName);
        if (definition == null)
            return true;
        if (!matchesRequirements(definition.getBrushFlagsRequirements(), brushFlags)
                || !matchesRequirements(definition.getSurfaceFlagsRequirements(), surfFlags)) {
            return false;
        }
        boolean ignoreSurfaceFlags = surfFlags == null;
        int storedScore = scoreOf(definition, ignoreSurfaceFlags);
        int best = bestScore(textureName, brushFlags, surfFlags, ignoreSurfaceFlags);
        return storedScore >= best;
    }

    private ToolTextureDefinition definitionFor(String textureName) {
        for (var entry : toolTextureDefinitions.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(textureName))
                return entry.getValue();
        }
        return null;
    }

    /// Highest score among definitions fixToolTexture would consider for this
    /// stored name. A higher score is a more specific tool texture that shares
    /// the surface property CompactTexinfos was allowed to merge.
    private int bestScore(
            String originalTextureName,
            Set<BrushFlag> brushFlags,
            Set<SurfaceFlag> surfFlags,
            boolean ignoreSurfaceFlags
    ) {
        boolean isClip = brushFlags.contains(BrushFlag.CONTENTS_PLAYERCLIP)
                || brushFlags.contains(BrushFlag.CONTENTS_MONSTERCLIP);
        return toolTextureDefinitions.entrySet().stream()
                .filter(ttEntry -> (isClip && clipOptimization) || matchesSurfaceProperty(ttEntry.getValue(), originalTextureName))
                .filter(ttEntry -> matchesRequirements(ttEntry.getValue().getBrushFlagsRequirements(), brushFlags))
                .filter(ttEntry -> (isClip && clipOptimization) || matchesRequirements(ttEntry.getValue().getSurfaceFlagsRequirements(), surfFlags))
                .mapToInt(entry -> scoreOf(entry.getValue(), ignoreSurfaceFlags))
                .max()
                .orElse(0);
    }

    private static int scoreOf(ToolTextureDefinition definition, boolean ignoreSurfaceFlags) {
        int brushFlagRequirements = definition.getBrushFlagsRequirements().size();
        int surfaceFlagRequirements = definition.getSurfaceFlagsRequirements().size();
        return brushFlagRequirements + (ignoreSurfaceFlags ? 0 : surfaceFlagRequirements);
    }

    public static boolean isNodraw(String textureName) {
        return textureName != null && textureName.toLowerCase(Locale.ROOT).contains("nodraw");
    }

    /// Because the optimization process in vbsp only reassigns texture with matching surface properties,
    /// we check if the original textures surface property (incase we know it), matches the proposed
    /// tooltexture definition.
    ///
    /// @param definition the proposed [ToolTextureDefinition]
    /// @param originalTextureName the original texture name or `null` if unknown
    /// @return `false`, if we know the surface properties don't match, otherwise `true`
    private boolean matchesSurfaceProperty(ToolTextureDefinition definition, String originalTextureName) {
        if (originalTextureName == null)
            return true;

        var originalSurfaceDefinition = toolTextureDefinitions.get(originalTextureName);
        if (originalSurfaceDefinition == null)
            return true;

        return equalsIgnoreCase(
                originalSurfaceDefinition.getSurfaceProperty().orElse(null),
                definition.getSurfaceProperty().orElse(null)
        );
    }

    /// Helper method to check if brush/surface-flag requirements match given one.
    private <T> boolean matchesRequirements(Map<T, Boolean> requirements, Set<T> set) {
        if (set == null)
            return true;

        return requirements
                .entrySet()
                .stream()
                .allMatch(entry -> set.contains(entry.getKey()) == entry.getValue());
    }

    /// In case we have multiple proposed tooltexture definitions, which match our requirements,
    /// we score them to select the 'best' one. We consider the tooltexture with the most requirements
    /// to be the best fit.
    /// 
    /// @return score, where bigger is a better fit
    private static int ttDefinitionScore(Map.Entry<String, ToolTextureDefinition> ttEntry, boolean ignoreSurfaceFlags) {
        return scoreOf(ttEntry.getValue(), ignoreSurfaceFlags);
    }
}
