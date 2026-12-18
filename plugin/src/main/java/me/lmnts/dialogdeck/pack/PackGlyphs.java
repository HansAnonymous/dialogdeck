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

    /** One bitmap provider entry: an asset drawn at a height and ascent. */
    public record Glyph(String asset, int height, int ascent, int codepoint, int drawnWidth) {
        public String character() {
            return new String(Character.toChars(codepoint));
        }

        /** How far the cursor moves after this glyph: drawn width plus 1. */
        public int advance() {
            return drawnWidth + 1;
        }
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
     * Every glyph the pack needs: a default variant per asset (PNG height,
     * ascent 13) plus one variant per distinct height/ascent a menu asks
     * for. Sorted by asset name, then height, then ascent.
     */
    public static List<Glyph> compute(List<AssetImage> assets, Collection<DialogDef> definitions) {
        Map<String, AssetImage> byName = new TreeMap<>();
        for (AssetImage asset : assets) {
            byName.put(asset.name(), asset);
        }
        Map<String, TreeSet<long[]>> variants = new TreeMap<>();
        for (String name : byName.keySet()) {
            TreeSet<long[]> set = new TreeSet<>(
                    Comparator.comparingLong((long[] v) -> v[0]).thenComparingLong(v -> v[1]));
            set.add(new long[]{byName.get(name).height(), 13});
            variants.put(name, set);
        }
        for (DialogDef def : definitions) {
            DialogDef.Background background = def.background();
            if (background == null || !byName.containsKey(background.asset())) {
                continue;
            }
            AssetImage asset = byName.get(background.asset());
            int height = background.height() != null ? background.height() : asset.height();
            variants.get(background.asset()).add(new long[]{height, background.ascent()});
        }
        List<Glyph> glyphs = new ArrayList<>();
        int codepoint = GLYPH_BASE;
        for (Map.Entry<String, TreeSet<long[]>> entry : variants.entrySet()) {
            AssetImage asset = byName.get(entry.getKey());
            for (long[] variant : entry.getValue()) {
                int height = (int) variant[0];
                int ascent = Math.min((int) variant[1], height);
                int drawnWidth = Math.max(1,
                        Math.round(asset.visibleWidth() * (float) height / asset.height()));
                glyphs.add(new Glyph(asset.name(), height, ascent, codepoint++, drawnWidth));
            }
        }
        return glyphs;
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
        int ascent = Math.min(background.ascent(), height);
        for (Glyph glyph : glyphs) {
            if (glyph.asset().equals(background.asset())
                    && glyph.height() == height && glyph.ascent() == ascent) {
                return glyph;
            }
        }
        return null;
    }
}
