package info.ata4.bspsrc.decompiler.modules.texture;

import info.ata4.bspsrc.lib.vector.Vector3d;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Formats a texture axis the way {@code VmfWriter} writes {@code uaxis} and
 * {@code vaxis}, then checks that VBSP's {@code axis / scale} float division
 * lands in the same 1e-4 bucket as the stored texinfo.
 *
 * <p>{@code vbsp} reads the bracket with {@code sscanf "%f"} and stores
 * {@code textureVecs = axis / textureWorldUnitsPerTexel} and
 * {@code lightmapVecs = axis / lightmapScale} in {@code TexinfoForBrushTexture}.
 * The lightmap shift is {@code (scale / lightmapScale) * shift}. Four decimal
 * places move a scale of 0.25 by about 2e-4. A recovered scale of
 * {@code 1/length} can also sit just below a stored scale of 0.25 and push the
 * lightmap shift across a 1e-4 bucket. The gate starts at eight decimal places
 * and widens until the written text round-trips. If the normalized axis misses
 * the lightmap bucket, the gate tries the scale implied by that shift.
 *
 * <p>VBSP is built with fast float math: {@code UAxis[i] / scale} compiles to
 * {@code UAxis[i] * (1 / scale)}, a float reciprocal and a float product
 * ({@link #vbspDiv}). sp_a3_00 side 69:7 written as
 * {@code [0.79330995 ...] 0.24999999} gives 3.1732402 in the recompiled BSP;
 * a true float division gives 3.1732399. Before the bucket gate, the writer
 * looks for text whose texture and lightmap rows equal the stored floats
 * exactly ({@link #exactText}).
 */
public final class TextureAxisText {

    /** Texture and lightmap vectors compare at 1e-4. */
    static final float SNAP = 1.0e-4f;
    /** Enough fraction digits for a float read back with {@code %f}. */
    public static final int MIN_DECIMALS = 8;
    private static final int MAX_DECIMALS = 17;

    private static final ThreadLocal<Map<Integer, DecimalFormat>> FORMATTERS = ThreadLocal.withInitial(HashMap::new);

    public record Written(String uText, String vText, boolean matched) {
    }

    private TextureAxisText() {
    }

    public static String format(TextureAxis tx, int axisDecimals, int scaleDecimals) {
        StringBuilder sb = new StringBuilder();
        sb.append('[');
        if (tx.axis == null || !tx.axis.isValid()) {
            sb.append("0 0 0 ");
        } else {
            sb.append(formatFloat(tx.axis.x(), axisDecimals)).append(' ');
            sb.append(formatFloat(tx.axis.y(), axisDecimals)).append(' ');
            sb.append(formatFloat(tx.axis.z(), axisDecimals)).append(' ');
        }
        sb.append(formatFloat(tx.shift, axisDecimals));
        sb.append("] ");
        sb.append(formatFloat(tx.tw, scaleDecimals));
        return sb.toString();
    }

    /**
     * @param original the stored texture row, xyz plus shift, in the brush's local space
     * @param origin   entity origin VBSP adds back onto the shift; null for world brushes
     */
    public static boolean matchesWritten(String text, float[] original, Vector3d origin) {
        float[] parsed = parse(text);
        if (parsed == null || original == null || original.length < 4 || parsed[4] == 0f) {
            return false;
        }
        float vx = vbspDiv(parsed[0], parsed[4]);
        float vy = vbspDiv(parsed[1], parsed[4]);
        float vz = vbspDiv(parsed[2], parsed[4]);
        float ox = origin == null ? 0f : (float) origin.x();
        float oy = origin == null ? 0f : (float) origin.y();
        float oz = origin == null ? 0f : (float) origin.z();
        float shift = parsed[3] + ((ox * vx + oy * vy) + oz * vz);
        return sameBucket(vx, original[0])
                && sameBucket(vy, original[1])
                && sameBucket(vz, original[2])
                && sameBucket(shift, original[3]);
    }

    /**
     * VBSP lightmap row for map version &gt;= 220: {@code axis / lightmapScale},
     * and {@code (scale / lightmapScale) * shift + dot(origin, lightmapAxis)}.
     */
    public static boolean matchesLightmap(String text, float[] light, int lightmapScale, Vector3d origin) {
        float[] parsed = parse(text);
        if (parsed == null || light == null || light.length < 4 || lightmapScale == 0 || parsed[4] == 0f) {
            return false;
        }
        float lx = vbspDiv(parsed[0], lightmapScale);
        float ly = vbspDiv(parsed[1], lightmapScale);
        float lz = vbspDiv(parsed[2], lightmapScale);
        float ox = origin == null ? 0f : (float) origin.x();
        float oy = origin == null ? 0f : (float) origin.y();
        float oz = origin == null ? 0f : (float) origin.z();
        float shiftScale = vbspDiv(parsed[4], lightmapScale);
        float shift = shiftScale * parsed[3] + ((ox * lx + oy * ly) + oz * lz);
        return sameBucket(lx, light[0])
                && sameBucket(ly, light[1])
                && sameBucket(lz, light[2])
                && sameBucket(shift, light[3]);
    }

    /**
     * Chooses the text that will be written. Configured precision is raised to
     * at least {@link #MIN_DECIMALS}. A failing width tries the next width.
     * The last try is the shortest float text. An unmatched result is still
     * text, and the caller counts it without dropping the side.
     */
    public static Written prepare(
            TextureAxis u,
            TextureAxis v,
            float[] uRow,
            float[] vRow,
            Vector3d origin,
            int axisDecimals,
            int scaleDecimals
    ) {
        return prepare(u, v, uRow, vRow, null, null, 0, origin, axisDecimals, scaleDecimals);
    }

    /**
     * Same gate as {@link #prepare(TextureAxis, TextureAxis, float[], float[], Vector3d, int, int)},
     * and it also requires VBSP's derived lightmap row to land in the stored buckets.
     * {@code lightmapScale} is the integer written as {@code lightmapscale}. Zero skips that check.
     */
    public static Written prepare(
            TextureAxis u,
            TextureAxis v,
            float[] uRow,
            float[] vRow,
            float[] uLight,
            float[] vLight,
            int lightmapScale,
            Vector3d origin,
            int axisDecimals,
            int scaleDecimals
    ) {
        int axisStart = Math.max(axisDecimals, MIN_DECIMALS);
        int scaleStart = Math.max(scaleDecimals, MIN_DECIMALS);
        Choice uChoice = choose(u, uRow, uLight, lightmapScale, origin, axisStart, scaleStart);
        Choice vChoice = choose(v, vRow, vLight, lightmapScale, origin, axisStart, scaleStart);
        return new Written(uChoice.text(), vChoice.text(), uChoice.matched() && vChoice.matched());
    }

    private record Choice(String text, boolean matched) {
    }

    private static Choice choose(
            TextureAxis normalized,
            float[] texRow,
            float[] lightRow,
            int lightmapScale,
            Vector3d origin,
            int axisStart,
            int scaleStart
    ) {
        TextureAxis implied = impliedAxis(texRow, lightRow, lightmapScale, origin);
        float[] seeds = scaleSeeds(normalized, implied);
        String exact = exactText(texRow, lightRow, lightmapScale, origin, seeds, true);
        if (exact == null) {
            exact = exactText(texRow, lightRow, lightmapScale, origin, seeds, false);
        }
        if (exact != null && consider(exact, texRow, lightRow, lightmapScale, origin).matched()) {
            return new Choice(exact, true);
        }
        return chooseBucket(normalized, implied, texRow, lightRow, lightmapScale, origin, axisStart, scaleStart);
    }

    private static Choice chooseBucket(
            TextureAxis normalized,
            TextureAxis implied,
            float[] texRow,
            float[] lightRow,
            int lightmapScale,
            Vector3d origin,
            int axisStart,
            int scaleStart
    ) {
        int limit = MAX_DECIMALS - Math.min(axisStart, scaleStart);
        Choice textureOnly = null;
        for (int extra = 0; extra <= limit; extra++) {
            int axis = Math.min(MAX_DECIMALS, axisStart + extra);
            int scale = Math.min(MAX_DECIMALS, scaleStart + extra);
            Choice choice = consider(format(normalized, axis, scale), texRow, lightRow, lightmapScale, origin);
            if (choice.matched()) {
                return choice;
            }
            if (textureOnly == null && matchesWritten(choice.text(), texRow, origin)) {
                textureOnly = choice;
            }
        }
        Choice exact = consider(formatExact(normalized), texRow, lightRow, lightmapScale, origin);
        if (exact.matched()) {
            return exact;
        }
        if (textureOnly == null && matchesWritten(exact.text(), texRow, origin)) {
            textureOnly = exact;
        }
        if (implied != null) {
            for (int extra = 0; extra <= limit; extra++) {
                int axis = Math.min(MAX_DECIMALS, axisStart + extra);
                int scale = Math.min(MAX_DECIMALS, scaleStart + extra);
                Choice choice = consider(format(implied, axis, scale), texRow, lightRow, lightmapScale, origin);
                if (choice.matched()) {
                    return choice;
                }
            }
            Choice impliedExact = consider(formatExact(implied), texRow, lightRow, lightmapScale, origin);
            if (impliedExact.matched()) {
                return impliedExact;
            }
        }
        if (textureOnly != null) {
            return new Choice(textureOnly.text(), false);
        }
        return new Choice(format(normalized, MAX_DECIMALS, MAX_DECIMALS), false);
    }

    /** VBSP's float division: a multiply by the float reciprocal (fast float math). */
    static float vbspDiv(float a, float b) {
        return a * (1f / b);
    }

    /**
     * Texture row exactly as VBSP builds it from {@code text}, or null.
     * {@code textures.cpp TexinfoForBrushTexture}: axis / scale, then
     * shift + dot(origin, vec) with the dot summed as ((x + y) + z).
     */
    static float[] vbspTextureRow(String text, Vector3d origin) {
        float[] p = parse(text);
        if (p == null || p[4] == 0f) {
            return null;
        }
        float vx = vbspDiv(p[0], p[4]);
        float vy = vbspDiv(p[1], p[4]);
        float vz = vbspDiv(p[2], p[4]);
        float ox = origin == null ? 0f : (float) origin.x();
        float oy = origin == null ? 0f : (float) origin.y();
        float oz = origin == null ? 0f : (float) origin.z();
        return new float[] {vx, vy, vz, p[3] + ((ox * vx + oy * vy) + oz * vz)};
    }

    /** Lightmap row exactly as VBSP builds it from {@code text}, or null. */
    static float[] vbspLightmapRow(String text, int lightmapScale, Vector3d origin) {
        float[] p = parse(text);
        if (p == null || lightmapScale == 0) {
            return null;
        }
        float lx = vbspDiv(p[0], lightmapScale);
        float ly = vbspDiv(p[1], lightmapScale);
        float lz = vbspDiv(p[2], lightmapScale);
        float ox = origin == null ? 0f : (float) origin.x();
        float oy = origin == null ? 0f : (float) origin.y();
        float oz = origin == null ? 0f : (float) origin.z();
        float shiftScale = vbspDiv(p[4], lightmapScale);
        return new float[] {lx, ly, lz, shiftScale * p[3] + ((ox * lx + oy * ly) + oz * lz)};
    }

    public static boolean matchesWrittenExactly(String text, float[] original, Vector3d origin) {
        return sameRow(vbspTextureRow(text, origin), original);
    }

    public static boolean matchesLightmapExactly(String text, float[] light, int lightmapScale, Vector3d origin) {
        return sameRow(vbspLightmapRow(text, lightmapScale, origin), light);
    }

    private static boolean sameRow(float[] built, float[] stored) {
        if (built == null || stored == null || stored.length < 4) {
            return false;
        }
        for (int i = 0; i < 4; i++) {
            if (built[i] != stored[i]) {
                return false;
            }
        }
        return true;
    }

    /** Written scales to try for an exact row: each seed, its 4-decimal rounding, and float neighbours. */
    private static float[] scaleSeeds(TextureAxis normalized, TextureAxis implied) {
        var seeds = new java.util.LinkedHashSet<Float>();
        for (TextureAxis tx : new TextureAxis[] {normalized, implied}) {
            if (tx == null || !Double.isFinite(tx.tw) || Math.abs(tx.tw) <= 1.0e-8) {
                continue;
            }
            float base = (float) tx.tw;
            float rounded = (float) (Math.round(tx.tw * 10000.0) / 10000.0);
            for (float seed : new float[] {rounded, base}) {
                if (seed == 0f) {
                    continue;
                }
                seeds.add(seed);
                for (int d = 1; d <= 3; d++) {
                    seeds.add(stepUlps(seed, d));
                    seeds.add(stepUlps(seed, -d));
                }
            }
        }
        float[] out = new float[seeds.size()];
        int i = 0;
        for (float f : seeds) {
            out[i++] = f;
        }
        return out;
    }

    /**
     * Text whose VBSP texture row equals {@code tex} exactly, and whose
     * lightmap row equals {@code light} exactly when {@code exactLight}.
     * The axis comes from the lightmap row times the lightmap scale (exact
     * for a power-of-two scale), or from the texture row times the scale.
     */
    static String exactText(float[] tex, float[] light, int lightmapScale, Vector3d origin,
                            float[] scales, boolean exactLight) {
        if (tex == null || tex.length < 4) {
            return null;
        }
        boolean useLight = light != null && light.length >= 4 && lightmapScale != 0;
        if (exactLight && !useLight) {
            return null;
        }
        float ox = origin == null ? 0f : (float) origin.x();
        float oy = origin == null ? 0f : (float) origin.y();
        float oz = origin == null ? 0f : (float) origin.z();
        for (float scale : scales) {
            if (!Float.isFinite(scale) || Math.abs(scale) <= 1.0e-8f) {
                continue;
            }
            float[] axis = new float[3];
            boolean ok = true;
            for (int i = 0; i < 3 && ok; i++) {
                axis[i] = axisComponent(tex[i], useLight ? light[i] : Float.NaN, lightmapScale, scale, exactLight);
                ok = !Float.isNaN(axis[i]);
            }
            if (!ok) {
                continue;
            }
            float dot = (ox * tex[0] + oy * tex[1]) + oz * tex[2];
            float base = tex[3] - dot;
            for (int k = 0; k <= 8; k++) {
                for (int sign : k == 0 ? new int[] {1} : new int[] {1, -1}) {
                    float shift = stepUlps(base, sign * k);
                    if (shift + dot != tex[3]) {
                        continue;
                    }
                    String text = exactFormat(axis, shift, scale);
                    if (!matchesWrittenExactly(text, tex, origin)) {
                        continue;
                    }
                    if (exactLight && !matchesLightmapExactly(text, light, lightmapScale, origin)) {
                        continue;
                    }
                    return text;
                }
            }
        }
        return null;
    }

    private static float axisComponent(float tex, float light, int lightmapScale, float scale, boolean exactLight) {
        float recip = 1f / scale;
        float[] seeds = Float.isNaN(light)
                ? new float[] {tex * scale}
                : new float[] {light * lightmapScale, tex * scale};
        for (float seed : seeds) {
            for (int k = 0; k <= 2; k++) {
                for (int sign : k == 0 ? new int[] {1} : new int[] {1, -1}) {
                    float a = stepUlps(seed, sign * k);
                    if (a * recip != tex) {
                        continue;
                    }
                    if (exactLight && vbspDiv(a, lightmapScale) != light) {
                        continue;
                    }
                    return a;
                }
            }
        }
        return Float.NaN;
    }

    private static float stepUlps(float value, int ulps) {
        float out = value;
        for (int i = 0; i < Math.abs(ulps); i++) {
            out = ulps > 0 ? Math.nextUp(out) : Math.nextDown(out);
        }
        return out;
    }

    private static String exactFormat(float[] axis, float shift, float scale) {
        return "[" + plain(axis[0]) + " " + plain(axis[1]) + " " + plain(axis[2]) + " " + plain(shift) + "] " + plain(scale);
    }

    /** Shortest text that reads back as this float, without an exponent. */
    private static String plain(float value) {
        if (value == 0f) {
            return Float.floatToRawIntBits(value) < 0 ? "-0" : "0";
        }
        String text = new java.math.BigDecimal(Float.toString(value)).stripTrailingZeros().toPlainString();
        return text;
    }

    private static Choice consider(
            String text,
            float[] texRow,
            float[] lightRow,
            int lightmapScale,
            Vector3d origin
    ) {
        boolean texture = matchesWritten(text, texRow, origin);
        boolean lightmap = lightRow == null || lightmapScale == 0
                || matchesLightmap(text, lightRow, lightmapScale, origin);
        return new Choice(text, texture && lightmap);
    }

    /**
     * Scale {@code lightmapShift * lightmapScale / textureShift}, with the axis
     * set to {@code textureVec * scale}. That is the scale VBSP stored when the
     * length of the divided axis is a hair under the written scale.
     */
    private static TextureAxis impliedAxis(float[] tex, float[] light, int lightmapScale, Vector3d origin) {
        if (tex == null || light == null || tex.length < 4 || light.length < 4 || lightmapScale == 0 || tex[3] == 0f) {
            return null;
        }
        float scale = (light[3] * lightmapScale) / tex[3];
        // A negative authored scale is valid (textures.cpp divides the axis by it).
        if (!Float.isFinite(scale) || Math.abs(scale) <= 1.0e-8f) {
            return null;
        }
        float ax = tex[0] * scale;
        float ay = tex[1] * scale;
        float az = tex[2] * scale;
        float ox = origin == null ? 0f : (float) origin.x();
        float oy = origin == null ? 0f : (float) origin.y();
        float oz = origin == null ? 0f : (float) origin.z();
        float writtenShift = tex[3] - ((ox * tex[0] + oy * tex[1]) + oz * tex[2]);
        if (!Float.isFinite(ax) || !Float.isFinite(ay) || !Float.isFinite(az) || !Float.isFinite(writtenShift)) {
            return null;
        }
        return new TextureAxis(ax, ay, az, writtenShift, scale);
    }

    private static String formatExact(TextureAxis tx) {
        return "["
                + Float.toString((float) tx.axis.x()) + " "
                + Float.toString((float) tx.axis.y()) + " "
                + Float.toString((float) tx.axis.z()) + " "
                + Float.toString((float) tx.shift)
                + "] "
                + Float.toString((float) tx.tw);
    }

    static float[] parse(String text) {
        if (text == null) {
            return null;
        }
        int open = text.indexOf('[');
        int close = text.indexOf(']');
        if (open < 0 || close <= open) {
            return null;
        }
        String[] parts = text.substring(open + 1, close).trim().split(" ");
        String scale = text.substring(close + 1).trim();
        if (parts.length != 4 || scale.isEmpty()) {
            return null;
        }
        try {
            return new float[] {
                    Float.parseFloat(parts[0]),
                    Float.parseFloat(parts[1]),
                    Float.parseFloat(parts[2]),
                    Float.parseFloat(parts[3]),
                    Float.parseFloat(scale)
            };
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static boolean sameBucket(float a, float b) {
        return quantize(a) == quantize(b);
    }

    private static float quantize(float value) {
        return Math.round(value / SNAP) * SNAP;
    }

    private static String formatFloat(double value, int decimalPlaces) {
        if (decimalPlaces <= 0) {
            return Double.toString(value);
        }
        return FORMATTERS.get()
                .computeIfAbsent(decimalPlaces, TextureAxisText::createFormatter)
                .format(value);
    }

    private static DecimalFormat createFormatter(int decimalPlaces) {
        var format = new DecimalFormat("0." + "#".repeat(decimalPlaces), new DecimalFormatSymbols(Locale.ENGLISH));
        format.setGroupingUsed(false);
        return format;
    }
}
