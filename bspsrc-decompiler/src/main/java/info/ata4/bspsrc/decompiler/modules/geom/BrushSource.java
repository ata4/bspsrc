/*
** 2011 April 5
**
** The author disclaims copyright to this source code.  In place of
** a legal notice, here is a blessing:
**    May you do good and not evil.
**    May you find forgiveness for yourself and forgive others.
**    May you share freely, never taking more than you give.
*/

package info.ata4.bspsrc.decompiler.modules.geom;

import info.ata4.bspsrc.decompiler.BspSourceConfig;
import info.ata4.bspsrc.decompiler.VmfWriter;
import info.ata4.bspsrc.decompiler.modules.BspDecompiler;
import info.ata4.bspsrc.decompiler.modules.BspProtection;
import info.ata4.bspsrc.decompiler.modules.ModuleDecompile;
import info.ata4.bspsrc.decompiler.modules.VmfMeta;
import info.ata4.bspsrc.decompiler.modules.texture.Texture;
import info.ata4.bspsrc.decompiler.modules.texture.TextureAxisText;
import info.ata4.bspsrc.decompiler.modules.texture.TextureBuilder;
import info.ata4.bspsrc.decompiler.modules.texture.TextureSource;
import info.ata4.bspsrc.decompiler.modules.texture.ToolTexture;
import info.ata4.bspsrc.decompiler.modules.texture.ToolTextureMatcher;
import info.ata4.bspsrc.decompiler.util.BspTreeStats;
import info.ata4.bspsrc.decompiler.util.OccluderMapper;
import info.ata4.bspsrc.decompiler.util.Winding;
import info.ata4.bspsrc.decompiler.util.WindingFactory;
import info.ata4.bspsrc.lib.BspFileReader;
import info.ata4.bspsrc.lib.struct.DBrush;
import info.ata4.bspsrc.lib.struct.DBrushSide;
import info.ata4.bspsrc.lib.struct.DModel;
import info.ata4.bspsrc.lib.struct.DPlane;
import info.ata4.bspsrc.lib.vector.Vector3d;
import info.ata4.bspsrc.lib.vector.Vector3f;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.*;

import static java.util.Objects.requireNonNull;

/**
 * Decompiling module to rebuild brushes from the LUMP_BRUSHES and LUMP_BRUSHSIDES lumps.
 *
 * Based on Vmex.vmfbrushes() and Vmex.writebrush()
 * 
 * @author Nico Bergemann <barracuda415 at yahoo.de>
 */
public class BrushSource extends ModuleDecompile {

    // logger
    private static final Logger L = LogManager.getLogger();

    private final WindingFactory windingFactory;
    private final OccluderMapper.ReallocationData occReallocationData;

    // sub-modules
    private final BspSourceConfig config;
    private final TextureSource texsrc;
    private final BspProtection bspprot;
    private final VmfMeta vmfmeta;
    private final BrushSideFaceMapper brushSideFaceMapper;

    // additional model data
    private List<DBrushModel> models = new ArrayList<>();

    // amount of world brushes
    private int worldbrushes = 0;

    // brush side ID mappings
    private Map<Integer, Integer> brushSideToID = new HashMap<>();
    private Map<Integer, Integer> brushIndexToID = new HashMap<>();

    // Sides whose three points did not survive the float plane snap or the face check.
    // The brush is still written. Those sides use Winding.buildPlane, as stock BSPSource does.
    private int hammerInvalidSides;
    private int hammerInvalidBrushes;
    // How the three plane points were chosen. Rotated and translated are counted on top of the other three.
    private int planeSourceWinding;
    private int planeSourceBasis;
    private int planeSourceStock;
    private int planeSourceRotated;
    private int planeSourceTranslated;
    private int planeExact;
    private int planeLoose;
    // Loose sides whose triple was chosen because the plane table resolved it
    // to the stored plane. Own-exact sides are not counted here.
    private int planeTableRescued;
    // Sides whose written texture text did not land in the stored texture and lightmap buckets.
    private int uvInvalidSides;
    private final VbspPlaneTable planeTable = new VbspPlaneTable();

    public int getHammerInvalidSides() {
        return hammerInvalidSides;
    }

    public int getHammerInvalidBrushes() {
        return hammerInvalidBrushes;
    }

    public int getPlaneExact() {
        return planeExact;
    }

    public int getPlaneLoose() {
        return planeLoose;
    }

    public int getPlaneSourceWinding() {
        return planeSourceWinding;
    }

    public int getPlaneSourceBasis() {
        return planeSourceBasis;
    }

    public int getPlaneSourceStock() {
        return planeSourceStock;
    }

    public int getPlaneSourceRotated() {
        return planeSourceRotated;
    }

    public int getPlaneSourceTranslated() {
        return planeSourceTranslated;
    }

    public int getPlaneTableRescued() {
        return planeTableRescued;
    }

    public int getUvInvalidSides() {
        return uvInvalidSides;
    }

    public BrushSource(
            BspFileReader reader, VmfWriter writer,
            BspSourceConfig config,
            TextureSource texsrc,
            BspProtection bspprot,
            VmfMeta vmfmeta,
            BrushSideFaceMapper brushSideFaceMapper,
            WindingFactory windingFactory,
            OccluderMapper.ReallocationData occReallocationData
    ) {
        super(reader, writer);

        this.config = requireNonNull(config);
        this.texsrc = requireNonNull(texsrc);
        this.bspprot = requireNonNull(bspprot);
        this.vmfmeta = requireNonNull(vmfmeta);
        this.brushSideFaceMapper = requireNonNull(brushSideFaceMapper);
        this.windingFactory = requireNonNull(windingFactory);
        this.occReallocationData = requireNonNull(occReallocationData);

        assignBrushes();
    }

    /**
     * @return {@code true}, if the specified brush was a func_detail entity
     */
    public boolean isFuncDetail(DBrush dBrush) {
        boolean potentialNonObjectBrushLadderDetail = BspDecompiler.usesNonObjectBrushLadders(bspFile.getAppId()) && dBrush.isLadder();
        return (potentialNonObjectBrushLadderDetail || dBrush.isSolid() || dBrush.isTranslucent()) && dBrush.isDetail();
    }

    /**
     * Returns the brush side VMF ID for the corresponding brush side index.
     * The brush side must have been previously written via
     * {@link #writeSide writeSide}.
     * 
     * @param ibrushside brush side index
     * @return brush side ID or -1 if the index isn't mapped yet
     */
    public int getBrushSideIDForIndex(int ibrushside) {
        if (brushSideToID.containsKey(ibrushside)) {
            return brushSideToID.get(ibrushside);
        }

        // not found
        return -1;
    }

    /**
     * Returns the brush VMF ID for the corresponding brush index.
     * The brush must have been previously written via
     * {@link #writeBrush writeBrush}.
     * 
     * @param ibrush brush index
     * @return brush ID or -1 if the index isn't mapped yet
     */
    public int getBrushIDForIndex(int ibrush) {
        if (brushIndexToID.containsKey(ibrush)) {
            return brushIndexToID.get(ibrush);
        }

        // not found
        return -1;
    }

    /**
     * Walks the map's BSP tree to associate brushes with entities and to find
     * the index of the last worldbrush.
     */
    private void assignBrushes() {
        // walk the BSP tree
        // to from the headnode of each model
        // to calculate the minimum and maximum brush in the tree
        // much simpler than the guessing method
        // plus this recovers null-faced brushes

        BspTreeStats tl = new BspTreeStats(bsp);

        // walk model 0 (worldspawn model)
        tl.walk(0);

        L.debug("Walked worldspawn tree");

        worldbrushes = tl.getMaxBrushLeaf() + 1;

        for (DModel model : bsp.models) {
            tl.reset();
            tl.walk(model.headnode);

            DBrushModel bmodel = new DBrushModel();
            bmodel.fstbrush = tl.getMinBrushLeaf();
            bmodel.numbrush = tl.getMaxBrushLeaf() - tl.getMinBrushLeaf() + 1;
            models.add(bmodel);
        }

        L.debug("Largest worldbrush: {}", worldbrushes);
    }

    /**
     * Writes all world brushes. Depending on the settings, some brushes may be
     * skipped so the entity decompiler can use them.
     */
    public void writeBrushes() {
        L.info("Writing brushes and planes");

        for (int i = 0; i < worldbrushes; i++) {
            DBrush brush = bsp.brushes.get(i);

            // skip details
            if (config.writeDetails && isFuncDetail(brush)) {
                continue;
            }

            // skip areaportals
            if (config.writeAreaportals && brush.isAreaportal()) {
                continue;
            }

            // only skip ladders if game uses object brush based ladders
            // see https://developer.valvesoftware.com/wiki/Working_Ladders
            if (config.writeLadders && brush.isLadder()
                    && !BspDecompiler.usesNonObjectBrushLadders(bspFile.getAppId())) {
                continue;
            }

            // NOTE: occluder brushes aren't worldbrushes, so they don't need to
            // be handled here

            writeBrush(i);
        }
    }

    public boolean writeBrush(int ibrush, Vector3d origin, Vector3d angles) {
        DBrush brush = bsp.brushes.get(ibrush);

        int brushID = vmfmeta.getUID();

        // map brush index to ID
        brushIndexToID.put(ibrush, brushID);

        List<PreparedSide> validBrushSides = new ArrayList<>();
        boolean brushUsedStockPlane = false;
        // Later sides of this brush must see earlier sides. A rejected brush
        // never reaches vbsp, so its planes are rolled back.
        VbspPlaneTable.Snapshot savedPlanes = planeTable.snapshot();
        boolean brushAccepted = false;
        var brushPlanes = new ArrayList<HammerPlane.Snap>();
        var brushWindings = new ArrayList<Winding>();

        try {
        // check and preprocess the brush sides before writing the brush
        for (int i = 0; i < brush.numside; i++) {
            int ibrushside = brush.fstside + i;
            DBrushSide brushSide = bsp.brushSides.get(ibrushside);

            // don't output surplus bevel faces - they lead to bad brushes
            if (brushSide.bevel) {
                continue;
            }

            try {
                Winding wind = windingFactory.fromSide(bsp, brush, brushSide).removeDegenerated();

                DPlane storedPlane;
                try {
                    storedPlane = bsp.planes.get(brushSide.pnum);
                } catch (IndexOutOfBoundsException ex) {
                    throw new BrushSideException("invalid plane index");
                }
                if (storedPlane == null || storedPlane.normal == null) {
                    throw new BrushSideException("missing plane");
                }

                // Snapped planes of a fan can clip an authored side away. vbsp
                // still emits that side. An axial collapse is the zero-area cap,
                // and those stay omitted. A recovered side is written only when
                // the text gate accepts it.
                boolean recovered = false;
                if (wind.size() < 3) {
                    if (HammerPlane.isAxial(storedPlane)) {
                        throw new BrushSideException(wind.isEmpty() ? "no vertices" : "less than 3 vertices");
                    }
                    Vector3d[] constructed = HammerPlane.basisOnPlane(storedPlane);
                    if (constructed == null) {
                        throw new BrushSideException(wind.isEmpty() ? "no vertices" : "less than 3 vertices");
                    }
                    wind = new Winding(constructed);
                    recovered = true;
                }

                if (windingFactory.isHuge(wind)) {
                    throw new BrushSideException("too big");
                }

                // A zero-area axial side is the empty bounds cap. An authored axial face keeps its area.
                if (HammerPlane.isAxialCap(storedPlane, wind.getArea())) {
                    throw new BrushSideException("zero-area axial bevel");
                }
                // AddBrushBevels moves every axial side to the front. EmitBrushes
                // appends the bounds planes it lacks, unmarked, at the end
                // (writebsp.cpp). An unmarked axial side after a non-axial side
                // is such a cap even when it cuts a sliver off the hull.
                if (isTrailingCap(brush, i, storedPlane)) {
                    throw new BrushSideException("trailing axial cap");
                }

                // The gate runs on the text that will be written, after rotation and origin.
                // vbsp reads that text with sscanf "%f". A non-zero entity origin is then
                // subtracted from the plane distance. A side that never passes is still
                // written, with stock plane points.
                Vector3d p0 = null;
                Vector3d p1 = null;
                Vector3d p2 = null;
                Winding placed = null;
                HammerPlane.PlaneSource planeSource = null;
                int decimals = config.vmfDoubleScale;

                boolean rotated = angles != null && (angles.x() != 0 || angles.y() != 0 || angles.z() != 0);
                // The written text is in world space. With baked entity rotation the
                // stored plane is still in model space, so the gate compares against
                // the rotated plane. Rotation keeps the distance. Without this the
                // gate accepted a reversed triple whose world normal happened to equal
                // the unrotated stored normal, leaving the brush open.
                DPlane gatePlane = rotated ? rotatePlane(storedPlane, angles) : storedPlane;
                // Candidates in preference order: winding triples, widest first,
                // then basis triangles on the model-space plane. The first one whose
                // own text gives the gate plane exactly wins. Otherwise the first
                // one whose plane-table lookup (earlier planes, then the origin
                // shift of the kept world plane) is the gate plane. Otherwise the
                // first one inside the vbsp epsilons, as before.
                var candidates = new ArrayList<Vector3d[]>();
                var sources = new ArrayList<HammerPlane.PlaneSource>();
                for (HammerPlane.Triple triple : HammerPlane.widestTriples(wind)) {
                    if (!rotated) {
                        HammerPlane.Snap cheap = HammerPlane.snapPlane(triple.p0(), triple.p1(), triple.p2());
                        if (!HammerPlane.worthWriting(cheap, storedPlane)) {
                            continue;
                        }
                    }
                    candidates.add(new Vector3d[] {triple.p0(), triple.p1(), triple.p2()});
                    sources.add(HammerPlane.PlaneSource.WINDING);
                }
                for (Vector3d[] basis : HammerPlane.basisCandidates(wind, storedPlane)) {
                    candidates.add(basis);
                    sources.add(HammerPlane.PlaneSource.BASIS);
                }
                int chosen = -1;
                int firstLoose = -1;
                int tableHit = -1;
                for (int c = 0; c < candidates.size(); c++) {
                    Vector3d[] t = candidates.get(c);
                    if (!acceptTriple(t[0], t[1], t[2], wind, gatePlane, origin, angles, decimals)) {
                        continue;
                    }
                    if (exactTriple(t[0], t[1], t[2], gatePlane, origin, angles, decimals)) {
                        chosen = c;
                        break;
                    }
                    if (tableHit < 0 && planeTable.resolvesExact(
                            place(t[0], origin, angles),
                            place(t[1], origin, angles),
                            place(t[2], origin, angles),
                            gatePlane, origin, decimals)) {
                        tableHit = c;
                    }
                    if (firstLoose < 0) {
                        firstLoose = c;
                    }
                }
                if (chosen >= 0) {
                    planeExact++;
                } else if (tableHit < 0 && firstLoose >= 0) {
                    planeLoose++;
                    if (config.debug) {
                        L.warn("plane_loose brush {} side {}", ibrush, i);
                    }
                }
                if (chosen < 0 && tableHit >= 0) {
                    chosen = tableHit;
                    planeTableRescued++;
                } else if (chosen < 0) {
                    chosen = firstLoose;
                }
                if (chosen >= 0) {
                    Vector3d[] t = candidates.get(chosen);
                    p0 = place(t[0], origin, angles);
                    p1 = place(t[1], origin, angles);
                    p2 = place(t[2], origin, angles);
                    placed = place(wind, origin, angles);
                    planeSource = sources.get(chosen);
                }

                if (planeSource == null && recovered) {
                    throw new BrushSideException("collapsed side did not pass the text gate");
                }

                if (planeSource == null) {
                    hammerInvalidSides++;
                    brushUsedStockPlane = true;
                    if (config.debug) {
                        L.warn("hammer_invalid brush {} side {}: text gate", ibrush, i);
                    }
                    placed = place(wind, origin, angles);
                    Vector3d[] plane = stockPlane(placed);
                    p0 = plane[0];
                    p1 = plane[1];
                    p2 = plane[2];
                }
                notePlaneSource(planeSource, angles, origin);

                HammerPlane.Snap keptPlane = planeTable.commitWritten(p0, p1, p2, origin, decimals);
                if (keptPlane != null) {
                    brushPlanes.add(keptPlane);
                    brushWindings.add(placed);
                }
                validBrushSides.add(new PreparedSide(ibrushside, placed, p0, p1, p2));
            } catch (BrushSideException ex) {
	            if (config.debug) {
                    L.warn("Skipped side {} of brush {}: {}", i, ibrush, ex.getMessage());

                }
            }
        }

        if (brushUsedStockPlane) {
            hammerInvalidBrushes++;
        }

        // all brush sides invalid = invalid brush
        if (validBrushSides.isEmpty()) {
            L.warn("Skipped empty brush {}", ibrush);
            return false;
        } 

        // skip brushes with less than three sides, they can't be compiled and
        // may crash older Hammer builds
        if (validBrushSides.size() < 3) {
            L.warn("Skipped brush {} with less than 3 sides", ibrush);
            return false;
        }

        brushAccepted = true;
        planeTable.commitAxialBounds(brushPlanes, brushWindings);

        // now write the brush
        writer.start("solid");
        writer.put("id", brushID);

        // write metadata for debugging
	    if (config.debug) {
            writer.start("bspsrc_debug");
            writer.put("brush_index", ibrush);
            writer.put("brush_contents", brush.contents.toString());
            writer.end("bspsrc_debug");
        }

        // write valid sides only
        for (PreparedSide side : validBrushSides) {
            writeSide(side.brushSideIndex, ibrush, side.winding, side.p0, side.p1, side.p2, origin, angles);
        }

        // add visgroup metadata if this is a protector detail brush
        if (!brush.isDetail() && bspprot.isProtectedBrush(brush)) {
            vmfmeta.writeMetaVisgroup("VMEX protector brushes");
        }

        writer.end("solid");

        return true;
        } finally {
            if (!brushAccepted) {
                planeTable.restore(savedPlanes);
            }
        }
    }

    public boolean writeBrush(int ibrush) {
        return writeBrush(ibrush, null, null);
    }

    private boolean writeSide(
            int ibrushside,
            int ibrush,
            Winding wind,
            Vector3d e1,
            Vector3d e2,
            Vector3d e3,
            Vector3d origin,
            Vector3d angles
    ) {
        var brush = bsp.brushes.get(ibrush);
        var brushSide = bsp.brushSides.get(ibrushside);

        // Plane-from-points uses (p0 - p1) cross (p2 - p1). The three points were
        // chosen so this normal matches the stored plane after the float snap.
        var cross = e1.sub(e2).cross(e3.sub(e2));
        var normal = cross.length() < 1e-12 ? Vector3d.BASE_VECTOR_Z : cross.normalize();
        
        var texinfo = TextureBuilder.lookupTexinfo(brushSide.texinfo, bsp.texinfos);
        var texdata = texinfo == null ? null : TextureBuilder.lookupTexdata(texinfo.texdata, bsp.texdatas);
        var texname = texdata == null ? null : TextureBuilder.lookupTexname(texdata.texname, bsp.texnames);
        
        // build texture
        Texture texture = null;
        boolean authoredUv = false;
        if (texname != null) {
            var usedTexname = config.fixCubemapTextures
                    ? texsrc.getFixedTextureNames().get(texdata.texname)
                    : texname;
            texture = TextureBuilder.buildFromTexinfo(texinfo, texdata, usedTexname, origin, angles, normal);
            authoredUv = texture != null;
        }
        if (texture == null)
            texture = TextureBuilder.buildFromNormal(normal, ToolTexture.SKIP);
        
        boolean noFaceForSide = brushSideFaceMapper.getOrigFaceIndex(ibrushside).isEmpty();
        boolean toolsName = isToolsTexture(texture.texture);
        String fixedToolTexture = null;
        // A tools/ material still has its name after CompactTexinfos when a face
        // referenced that texinfo. Match those too. Visible world materials stay.
        if (config.fixToolTextures && (noFaceForSide || toolsName)) {
            boolean isOccluderBrush = occReallocationData.isOccluderBrush(ibrush);
            boolean isOccluderBrushSide = occReallocationData.isOccluderBrushSide(ibrush, ibrushside - brush.fstside);

            fixedToolTexture = TextureBuilder.fixToolTexture(
                    texture.texture,
                    isOccluderBrush,
                    isOccluderBrushSide,
                    brush.contents,
                    texinfo == null ? null : texinfo.flags,
                    texsrc.getToolTextureMatcher()
            );
            boolean keepNamedTool = toolsName
                    && fixedToolTexture != null
                    && ToolTextureMatcher.isNodraw(fixedToolTexture)
                    && !ToolTextureMatcher.isNodraw(texture.texture);
            if (fixedToolTexture != null && !keepNamedTool)
                texture.texture = fixedToolTexture;
        }
        if (config.nodrawInvisibleSides && noFaceForSide && fixedToolTexture == null) {
            texture = TextureBuilder.buildFromNormal(normal, ToolTexture.NODRAW);
            authoredUv = false;
        }
        // Rotated instance brushes are written in the entity frame. The stored
        // rows are model-space, so the text gate would compare the wrong vectors.
        if (authoredUv && !rotated(angles)) {
            var written = TextureAxisText.prepare(
                    texture.u,
                    texture.v,
                    texinfo.textureVecsTexels[0],
                    texinfo.textureVecsTexels[1],
                    texinfo.lightmapVecsLuxels[0],
                    texinfo.lightmapVecsLuxels[1],
                    texture.lmscale,
                    origin,
                    config.vmfDoubleScaleTextureAxes,
                    config.vmfDoubleScaleTextureScale);
            texture.uText = written.uText();
            texture.vText = written.vText();
            if (!written.matched()) {
                uvInvalidSides++;
                L.warn("uv_invalid brush {} side {}", ibrush, ibrushside);
            }
        }

        // set custom face texture string
        if (!config.faceTexture.isEmpty()) {
            texture.texture = config.faceTexture;
        }

        var origFace = brushSideFaceMapper.getOrigFaceIndex(ibrushside);
        int sideID = vmfmeta.takeStoredId(origFace.map(vmfmeta::storedIdForOrigFace).orElse(-1));
        if (sideID < 0) {
            sideID = vmfmeta.getUID();
        }

        // add side id to cubemap side list
        if (texdata != null) {
            texsrc.addBrushSideID(texdata.texname, sideID, windingCenter(wind), normal);
        }

        // map brush side index to brush side ID
        brushSideToID.put(ibrushside, sideID);

        int smoothingGroups = origFace
                .map(bsp.origFaces::get)
                .map(dFace -> dFace.smoothingGroups)
                .orElse(0);

        writer.start("side");
        writer.put("id", sideID);

        // write metadata for debugging
	    if (config.debug) {
            writer.start("bspsrc_debug");
            writer.put("brushside_index", ibrushside);
            writer.put("normal", normal);
            writer.put("winding", wind.toString());

            if (!texture.texture.equals(texname)) {
                writer.put("original_material", texture.texture);
            }

            if (brushSide.texinfo != -1) {
                writer.put("texinfo_index", brushSide.texinfo);
                writer.put("texinfo_flags", bsp.texinfos.get(brushSide.texinfo).flags.toString());
                float[][] tvec = bsp.texinfos.get(brushSide.texinfo).textureVecsTexels;
                writer.put("texturevecs_u", Arrays.toString(tvec[0]));
                writer.put("texturevecs_v", Arrays.toString(tvec[1]));
                var uaxis = new Vector3d(tvec[0][0], tvec[0][1], tvec[0][2]);
                var vaxis = new Vector3d(tvec[1][0], tvec[1][1], tvec[1][2]);
                var texNorm = uaxis.cross(vaxis);
                double angle = Math.toDegrees(Math.acos(normal.dot(texNorm) / texNorm.length()));
                writer.put("input_uv_normal", texNorm);
                writer.put("input_uv_angle", Double.isNaN(angle) ? 0 : angle);
                texNorm = texture.u.axis.cross(texture.v.axis);
                angle = Math.toDegrees(Math.acos(normal.dot(texNorm)));
                writer.put("output_uv_normal", texNorm);
                writer.put("output_uv_angle", Double.isNaN(angle) ? 0 : angle);
            }
            writer.end("bspsrc_debug");
        }

        writer.put("plane", e1, e2, e3);
        writer.put("smoothing_groups", smoothingGroups);
        writer.put(texture);

        writer.end("side");

        return true;
    }

    public boolean writeModel(int imodel, Vector3d origin, Vector3d angles) {
        DBrushModel bmodel;

        try {
            bmodel = models.get(imodel);
        } catch (IndexOutOfBoundsException ex) {
            L.warn("Invalid model index {}", imodel);
            return false;
        }

        for (int i = 0; i < bmodel.numbrush; i++) {
            writeBrush(bmodel.fstbrush + i, origin, angles);
        }

        return true;
    }

    public boolean writeModel(int imodel) {
        return writeModel(imodel);
    }

    private static Vector3d windingCenter(Winding wind) {
        if (wind == null || wind.isEmpty()) {
            return null;
        }
        double x = 0, y = 0, z = 0;
        int n = 0;
        for (Vector3d v : wind) {
            x += v.x();
            y += v.y();
            z += v.z();
            n++;
        }
        return new Vector3d(x / n, y / n, z / n);
    }

    private static boolean rotated(Vector3d angles) {
        return angles != null && (angles.x() != 0 || angles.y() != 0 || angles.z() != 0);
    }

    public int getWorldbrushes() {
        return worldbrushes;
    }

    private static boolean isToolsTexture(String name) {
        return name != null && name.regionMatches(true, 0, "tools/", 0, 6);
    }

    private static class DBrushModel {
        private int fstbrush;
        private int numbrush;
    }

    /**
     * Places the triple, then requires the formatted VMF text to reproduce the
     * stored plane and the placed face to pass the face check.
     */
    private boolean acceptTriple(
            Vector3d a, Vector3d b, Vector3d c,
            Winding wind, DPlane storedPlane,
            Vector3d origin, Vector3d angles, int decimals
    ) {
        Vector3d q0 = place(a, origin, angles);
        Vector3d q1 = place(b, origin, angles);
        Vector3d q2 = place(c, origin, angles);
        if (!isPlaneTriple(q0, q1, q2)) {
            return false;
        }
        if (!HammerPlane.matchesWritten(q0, q1, q2, storedPlane, origin, decimals)) {
            return false;
        }
        Winding moved = place(wind, origin, angles);
        var rounded = new ArrayList<Vector3d>(moved.size());
        for (Vector3d vertex : moved) {
            rounded.add(HammerPlane.roundVertex(vertex));
        }
        return HammerPlane.checkFace(rounded, q0, q1, q2) == null;
    }

    /**
     * Model-space plane carried into world orientation by the baked entity
     * rotation. Rotation about the model origin keeps the distance; the entity
     * origin is removed later by {@link HammerPlane#matchesWritten}.
     */
    static DPlane rotatePlane(DPlane plane, Vector3d angles) {
        Vector3d n = Vector3d.fromFloat(plane.normal).rotate(angles);
        var out = new DPlane();
        out.normal = new Vector3f((float) n.x(), (float) n.y(), (float) n.z());
        out.dist = plane.dist;
        out.type = plane.type;
        return out;
    }

    private static boolean exactTriple(
            Vector3d a, Vector3d b, Vector3d c,
            DPlane storedPlane, Vector3d origin, Vector3d angles, int decimals
    ) {
        return HammerPlane.matchesWrittenExactly(
                place(a, origin, angles), place(b, origin, angles), place(c, origin, angles),
                storedPlane, origin, decimals);
    }

    private void notePlaneSource(HammerPlane.PlaneSource source, Vector3d angles, Vector3d origin) {
        if (source == HammerPlane.PlaneSource.BASIS) {
            planeSourceBasis++;
        } else if (source == HammerPlane.PlaneSource.WINDING) {
            planeSourceWinding++;
        } else {
            planeSourceStock++;
        }
        if (angles != null && (angles.x() != 0 || angles.y() != 0 || angles.z() != 0)) {
            planeSourceRotated++;
        }
        if (origin != null && (origin.x() != 0 || origin.y() != 0 || origin.z() != 0)) {
            planeSourceTranslated++;
        }
    }

    private static Winding place(Winding wind, Vector3d origin, Vector3d angles) {
        if (angles != null) {
            wind = wind.rotate(angles);
        }
        if (origin != null) {
            wind = wind.translate(origin);
        }
        return wind;
    }

    private static Vector3d place(Vector3d point, Vector3d origin, Vector3d angles) {
        if (angles != null) {
            point = point.rotate(angles);
        }
        if (origin != null) {
            point = point.add(origin);
        }
        return point;
    }

    private static boolean isPlaneTriple(Vector3d p0, Vector3d p1, Vector3d p2) {
        return p0.isValid() && p1.isValid() && p2.isValid()
                && !p0.equals(p1) && !p0.equals(p2) && !p1.equals(p2);
    }

    /** Stock plane: the largest-area triple from {@link Winding#buildPlane}. */
    private static Vector3d[] stockPlane(Winding wind) throws BrushSideException {
        Vector3d[] plane;
        try {
            plane = wind.buildPlane();
        } catch (RuntimeException ex) {
            throw new BrushSideException("invalid plane");
        }
        if (plane == null || plane.length < 3 || !isPlaneTriple(plane[0], plane[1], plane[2])) {
            throw new BrushSideException("invalid plane");
        }
        return plane;
    }

    private double writtenArea(DBrush brush, DBrushSide side) {
        try {
            return windingFactory.fromSide(bsp, brush, side).removeDegenerated().getArea();
        } catch (RuntimeException ex) {
            return 0;
        }
    }

    /** Sign of the axis component of an axial plane (type 0-2). */
    private static int axisSign(DPlane plane) {
        float c = plane.type == 0 ? plane.normal.x() : plane.type == 1 ? plane.normal.y() : plane.normal.z();
        return c > 0 ? 1 : -1;
    }

    /**
     * vbsp counts a side as axial only when its normal is exactly a unit axis
     * (map.cpp AddBrushBevels: {@code normal[axis] == dir}, plane type 0-2).
     * The first such side per axis direction is moved to slots 0-5. A cap is
     * an exactly axial side that comes after a non-axial side and repeats a
     * direction an earlier side already holds.
     */
    private boolean isTrailingCap(DBrush brush, int sideOrdinal, DPlane plane) {
        if (plane.type > 2) {
            return false;
        }
        boolean afterNonAxial = false;
        boolean directionTaken = false;
        for (int j = 0; j < sideOrdinal; j++) {
            DBrushSide earlier = bsp.brushSides.get(brush.fstside + j);
            if (earlier.pnum < 0 || earlier.pnum >= bsp.planes.size()) {
                continue;
            }
            DPlane other = bsp.planes.get(earlier.pnum);
            if (other.type > 2) {
                afterNonAxial = true;
            } else if (!earlier.bevel && other.type == plane.type && axisSign(other) == axisSign(plane)
                    && writtenArea(brush, earlier) > HammerPlane.AXIAL_CAP_AREA) {
                // Only when that side is written. On one shipping brush the cap
                // at x >= -64 cuts side 0 (x >= -64.032) to zero area, so side 0
                // is dropped and the cap is the only -x bound left.
                directionTaken = true;
            }
        }
        return afterNonAxial && directionTaken;
    }

    private record PreparedSide(
            int brushSideIndex,
            Winding winding,
            Vector3d p0,
            Vector3d p1,
            Vector3d p2
    ) {
    }

    private static class BrushSideException extends Exception {
        BrushSideException(String message) {
            super(message);
        }
    }
}
