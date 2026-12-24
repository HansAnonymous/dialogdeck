package me.lmnts.dialogdeck.pack;

import me.lmnts.dialogdeck.model.DialogDef;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Assigns private use area codepoints to background glyphs and negative
 * space shifts. The assignment is a pure function of the asset set and the
 * menus referencing them, sorted by name, so the pack builder and the title
 * renderer always agree without sharing state. Rebuild the pack after
 * adding assets or changing a background height or offsetY, since that is
 * what puts the glyphs into the pack players download.
 */
public final class PackGlyphs {
    /** Shift characters live at U+E000.., asset glyphs at U+E100... */
    static final int SPACE_BASE = 0xE000;
    static final int GLYPH_BASE = 0xE100;

    /** Binary shift steps; any offset in -1023..1023 composes from these. */
    static final int[] SHIFT_STEPS = {1, 2, 4, 8, 16, 32, 64, 128, 256, 512};

    private PackGlyphs() {
    }

    /** One PNG from the assets folder, with its visible (non-transparent) width. */
    public record AssetImage(String name, int width, int height, int visibleWidth, byte[] png) {
    }

    /**
     * One bitmap provider entry: an asset drawn at a width, height and
     * ascent. The provider height written to the font is the ascent, which
     * is at least the drawn height. When ascent is greater than the drawn
     * height (a drawn element floating above the canvas bottom), the pack
     * builder generates a derived texture with transparent padding below
     * the image, so the client rule ascent <= height still holds.
     */
    public record Glyph(String asset, int drawnWidth, int height, int ascent,
                        int codepoint, String texture) {
        public String character() {
            return new String(Character.toChars(codepoint));
        }

        /** How far the cursor moves after this glyph: drawn width plus 1. */
        public int advance() {
            return drawnWidth + 1;
        }

        /**
         * The height written to the bitmap provider. The client requires
         * ascent <= provider height, so floating drawn elements raise it
         * to the ascent and pad the texture instead of stretching.
         */
        public int providerHeight() {
            return Math.max(ascent, height);
        }

        /** True when the builder must generate a padded/resized texture. */
        public boolean derived() {
            return !texture.equals(asset + ".png");
        }
    }

    /** A requested glyph variant before codepoint assignment. */
    record Variant(String asset, int drawnWidth, int height, int ascent) {
    }

    /** Codepoint for a single shift step, positive steps first, then negative. */
    static int shiftCodepoint(int step) {
        for (int i = 0; i < SHIFT_STEPS.length; i++) {
            if (SHIFT_STEPS[i] == Math.abs(step)) {
                return SPACE_BASE + (step > 0 ? i : SHIFT_STEPS.length + i);
            }
        }
        throw new IllegalArgumentException("not a shift step: " + step);
    }

    /** All space provider advances, codepoint to pixels, in codepoint order. */
    public static Map<Integer, Integer> spaceAdvances() {
        Map<Integer, Integer> advances = new LinkedHashMap<>();
        for (int step : SHIFT_STEPS) {
            advances.put(shiftCodepoint(step), step);
        }
        for (int step : SHIFT_STEPS) {
            advances.put(shiftCodepoint(-step), -step);
        }
        return advances;
    }

    /** Characters that move the cursor by the given pixels (may be empty). */
    public static String shift(int pixels) {
        int clamped = Math.max(-1023, Math.min(1023, pixels));
        StringBuilder out = new StringBuilder();
        int remaining = Math.abs(clamped);
        for (int i = SHIFT_STEPS.length - 1; i >= 0; i--) {
            if (remaining >= SHIFT_STEPS[i]) {
                remaining -= SHIFT_STEPS[i];
                out.appendCodePoint(shiftCodepoint(clamped > 0 ? SHIFT_STEPS[i] : -SHIFT_STEPS[i]));
            }
        }
        return out.toString();
    }

    /**
     * Every glyph the pack needs: a default variant per asset (PNG size,
     * ascent 13) plus one variant per distinct drawn size and ascent a
     * menu background or drawn dialog asks for. Sorted by asset name, then
     * drawn width, height, ascent, so codepoints are a pure function of
     * the asset set and definitions.
     */
    public static List<Glyph> compute(List<AssetImage> assets, Collection<DialogDef> definitions) {
        Map<String, AssetImage> byName = new TreeMap<>();
        for (AssetImage asset : assets) {
            byName.put(asset.name(), asset);
        }
        TreeSet<Variant> variants = new TreeSet<>(Comparator
                .comparing(Variant::asset)
                .thenComparingInt(Variant::drawnWidth)
                .thenComparingInt(Variant::height)
                .thenComparingInt(Variant::ascent));
        for (AssetImage asset : byName.values()) {
            variants.add(new Variant(asset.name(), asset.visibleWidth(), asset.height(), 13));
        }
        for (DialogDef def : definitions) {
            variants.addAll(requestedVariants(def, byName));
        }
        List<Glyph> glyphs = new ArrayList<>();
        int codepoint = GLYPH_BASE;
        for (Variant variant : variants) {
            AssetImage asset = byName.get(variant.asset());
            int ascent = variant.ascent();
            // The original texture serves a variant unchanged when the drawn
            // size keeps the PNG aspect and no padding is needed. Menu
            // backgrounds (ascent 13-ish, height = PNG or scaled) hit this.
            boolean aspectKept = Math.abs(
                    variant.drawnWidth() * (long) asset.height()
                            - asset.visibleWidth() * (long) variant.height()) <= asset.height();
            String texture = (aspectKept && ascent <= variant.height())
                    ? variant.asset() + ".png"
                    : variant.asset() + "__w" + variant.drawnWidth()
                            + "_h" + variant.height() + "_a" + ascent + ".png";
            glyphs.add(new Glyph(variant.asset(), variant.drawnWidth(), variant.height(),
                    ascent, codepoint++, texture));
        }
        return glyphs;
    }

    /** Variants one definition needs, skipping assets that do not exist. */
    static List<Variant> requestedVariants(DialogDef def, Map<String, AssetImage> byName) {
        List<Variant> out = new ArrayList<>();
        DialogDef.Background background = def.background();
        if (background != null && byName.containsKey(background.asset())) {
            AssetImage asset = byName.get(background.asset());
            int height = background.height() != null ? background.height() : asset.height();
            int drawnWidth = Math.max(1,
                    Math.round(asset.visibleWidth() * (float) height / asset.height()));
            int ascent = Math.min(background.ascent(), height);
            out.add(new Variant(background.asset(), drawnWidth, height, ascent));
        }
        if (def.isDrawn() && def.canvas() != null) {
            int canvasWidth = def.canvas().widthOrDefault();
            int canvasHeight = def.canvas().heightOrDefault();
            String bg = def.canvas().background();
            if (bg != null && !bg.isBlank() && byName.containsKey(bg)) {
                out.add(new Variant(bg, canvasWidth, canvasHeight, canvasHeight));
            }
            for (DialogDef.Element element : def.elements()) {
                if (element.isImage() && element.asset() != null
                        && byName.containsKey(element.asset())
                        && element.width() != null && element.height() != null) {
                    // Baseline sits at the canvas bottom, so an element at
                    // y needs ascent = canvasHeight - y to land its top at y.
                    int ascent = canvasHeight - element.yOrDefault();
                    out.add(new Variant(element.asset(), element.width(),
                            element.height(), ascent));
                }
            }
        }
        return out;
    }

    /** The glyph a menu background needs, or null if its asset is unknown. */
    public static Glyph find(List<Glyph> glyphs, List<AssetImage> assets,
                             DialogDef.Background background) {
        AssetImage asset = assets.stream()
                .filter(a -> a.name().equals(background.asset()))
                .findFirst()
                .orElse(null);
        if (asset == null) {
            return null;
        }
        int height = background.height() != null ? background.height() : asset.height();
        int drawnWidth = Math.max(1,
                Math.round(asset.visibleWidth() * (float) height / asset.height()));
        int ascent = Math.min(background.ascent(), height);
        return find(glyphs, background.asset(), drawnWidth, height, ascent);
    }

    /** The glyph for one exact variant, or null when not in the pack. */
    public static Glyph find(List<Glyph> glyphs, String asset, int drawnWidth,
                             int height, int ascent) {
        for (Glyph glyph : glyphs) {
            if (glyph.asset().equals(asset) && glyph.drawnWidth() == drawnWidth
                    && glyph.height() == height && glyph.ascent() == ascent) {
                return glyph;
            }
        }
        return null;
    }
}
