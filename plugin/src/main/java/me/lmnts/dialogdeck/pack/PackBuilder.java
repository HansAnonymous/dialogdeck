package me.lmnts.dialogdeck.pack;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import me.lmnts.dialogdeck.model.DialogDef;
import me.lmnts.dialogdeck.model.DialogValidator;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Builds the DialogDeck resource pack from the PNGs in the assets folder:
 * pack.mcmeta, one font (dialogdeck:gui) with a space provider for shifts
 * and a bitmap provider per background glyph, and the textures. The zip is
 * deterministic (sorted entries, fixed timestamps), so the SHA-1 only
 * changes when the assets or menus actually change.
 */
public final class PackBuilder {
    /** Minecraft 26.3 resource pack format is 97.1. */
    static final int PACK_FORMAT_MAJOR = 97;
    static final int PACK_FORMAT_MINOR = 1;

    private PackBuilder() {
    }

    public record ScanResult(List<PackGlyphs.AssetImage> assets, List<String> warnings) {
    }

    public record BuildResult(byte[] zip, String sha1, int assetCount, int glyphCount,
                              List<String> warnings) {
    }

    /**
     * Reads every usable PNG in the folder. Files whose name is not a valid
     * asset name, or that are not readable PNGs, are skipped with a warning.
     */
    public static ScanResult scan(Path assetsFolder) {
        List<PackGlyphs.AssetImage> assets = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        if (!Files.isDirectory(assetsFolder)) {
            return new ScanResult(List.of(), List.of());
        }
        List<Path> files;
        try (Stream<Path> stream = Files.list(assetsFolder)) {
            files = stream
                    .filter(p -> p.getFileName().toString().endsWith(".png"))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            return new ScanResult(List.of(),
                    List.of("could not read assets folder: " + e.getMessage()));
        }
        for (Path file : files) {
            String fileName = file.getFileName().toString();
            String name = fileName.substring(0, fileName.length() - ".png".length());
            if (!DialogValidator.ASSET_NAME.matcher(name).matches()) {
                warnings.add(fileName + ": asset names must be lowercase letters, digits, "
                        + "- or _, skipping");
                continue;
            }
            try {
                byte[] png = Files.readAllBytes(file);
                BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
                if (image == null) {
                    warnings.add(fileName + ": not a readable PNG, skipping");
                    continue;
                }
                assets.add(new PackGlyphs.AssetImage(name, image.getWidth(), image.getHeight(),
                        visibleWidth(image), png));
            } catch (IOException e) {
                warnings.add(fileName + ": could not read (" + e.getMessage() + "), skipping");
            }
        }
        assets.sort(Comparator.comparing(PackGlyphs.AssetImage::name));
        return new ScanResult(List.copyOf(assets), List.copyOf(warnings));
    }

    /** Rightmost column with a visible pixel, plus one. Drives glyph advance. */
    static int visibleWidth(BufferedImage image) {
        for (int x = image.getWidth() - 1; x >= 0; x--) {
            for (int y = 0; y < image.getHeight(); y++) {
                if ((image.getRGB(x, y) >>> 24) != 0) {
                    return x + 1;
                }
            }
        }
        return image.getWidth();
    }

    public static BuildResult build(List<PackGlyphs.AssetImage> assets,
                                    Collection<DialogDef> definitions) throws IOException {
        List<PackGlyphs.Glyph> glyphs = PackGlyphs.compute(assets, definitions);
        Map<String, PackGlyphs.AssetImage> byName = new TreeMap<>();
        for (PackGlyphs.AssetImage asset : assets) {
            byName.put(asset.name(), asset);
        }
        Map<String, byte[]> entries = new TreeMap<>();
        List<String> warnings = new ArrayList<>();
        entries.put("pack.mcmeta", packMcmeta().getBytes(StandardCharsets.UTF_8));
        entries.put("assets/dialogdeck/font/gui.json",
                fontJson(glyphs).getBytes(StandardCharsets.UTF_8));
        for (PackGlyphs.AssetImage asset : assets) {
            entries.put("assets/dialogdeck/textures/gui/" + asset.name() + ".png", asset.png());
        }
        for (PackGlyphs.Glyph glyph : glyphs) {
            if (!glyph.derived()) {
                continue;
            }
            byte[] derived = derivedTexture(byName.get(glyph.asset()), glyph, warnings);
            if (derived != null) {
                entries.put("assets/dialogdeck/textures/gui/" + glyph.texture(), derived);
            }
        }
        byte[] zip = zip(entries);
        return new BuildResult(zip, sha1(zip), assets.size(), glyphs.size(),
                List.copyOf(warnings));
    }

    /**
     * Generates the texture for a glyph whose drawn size or ascent does not
     * match the raw PNG: the image resized to the drawn aspect at the top
     * of a transparent canvas tall enough that provider height = ascent
     * still draws it at exactly the requested size. Deterministic for the
     * same input PNG and variant.
     */
    static byte[] derivedTexture(PackGlyphs.AssetImage asset, PackGlyphs.Glyph glyph,
                                 List<String> warnings) throws IOException {
        int providerHeight = glyph.providerHeight();
        long textureHeight = Math.round(
                asset.visibleWidth() * (double) providerHeight / glyph.drawnWidth());
        long imageHeight = Math.round(
                glyph.height() * (double) asset.visibleWidth() / glyph.drawnWidth());
        if (textureHeight < 1 || textureHeight > 8192 || imageHeight < 1) {
            warnings.add("glyph for " + glyph.asset() + " at " + glyph.drawnWidth() + "x"
                    + glyph.height() + " needs an unreasonable texture, skipping");
            return null;
        }
        BufferedImage source = ImageIO.read(new ByteArrayInputStream(asset.png()));
        if (source == null) {
            warnings.add("could not decode " + asset.name() + ".png for a derived texture");
            return null;
        }
        BufferedImage canvas = new BufferedImage(asset.width(), (int) textureHeight,
                BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D graphics = canvas.createGraphics();
        graphics.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,
                java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        graphics.drawImage(source, 0, 0, asset.width(), (int) imageHeight, null);
        graphics.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(canvas, "png", out);
        return out.toByteArray();
    }

    static String packMcmeta() {
        JsonObject pack = new JsonObject();
        pack.addProperty("description", "DialogDeck drawn GUIs");
        // pack_format is the legacy whole number for older tools; 26.3 reads
        // the min/max range, format 97.1.
        pack.addProperty("pack_format", PACK_FORMAT_MAJOR);
        JsonArray min = new JsonArray();
        min.add(PACK_FORMAT_MAJOR);
        min.add(PACK_FORMAT_MINOR);
        JsonArray max = new JsonArray();
        max.add(PACK_FORMAT_MAJOR);
        max.add(PACK_FORMAT_MINOR);
        pack.add("min_format", min);
        pack.add("max_format", max);
        JsonObject root = new JsonObject();
        root.add("pack", pack);
        return new GsonBuilder().setPrettyPrinting().create().toJson(root) + "\n";
    }

    static String fontJson(List<PackGlyphs.Glyph> glyphs) {
        JsonArray providers = new JsonArray();
        JsonObject space = new JsonObject();
        space.addProperty("type", "space");
        JsonObject advances = new JsonObject();
        for (Map.Entry<Integer, Integer> advance : PackGlyphs.spaceAdvances().entrySet()) {
            advances.addProperty(new String(Character.toChars(advance.getKey())), advance.getValue());
        }
        space.add("advances", advances);
        providers.add(space);
        for (PackGlyphs.Glyph glyph : glyphs) {
            JsonObject bitmap = new JsonObject();
            bitmap.addProperty("type", "bitmap");
            bitmap.addProperty("file", "dialogdeck:gui/" + glyph.texture());
            bitmap.addProperty("ascent", glyph.ascent());
            bitmap.addProperty("height", glyph.providerHeight());
            JsonArray chars = new JsonArray();
            chars.add(glyph.character());
            bitmap.add("chars", chars);
            providers.add(bitmap);
        }
        JsonObject root = new JsonObject();
        root.add("providers", providers);
        // Gson escapes the private use characters as unicode escapes, which
        // is exactly what the client expects in a font file.
        return new GsonBuilder().setPrettyPrinting().create().toJson(root) + "\n";
    }

    private static byte[] zip(Map<String, byte[]> entries) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                ZipEntry zipEntry = new ZipEntry(entry.getKey());
                // Fixed timestamp: the hash must only move when content does.
                zipEntry.setTimeLocal(LocalDateTime.of(1980, 1, 1, 0, 0));
                zip.putNextEntry(zipEntry);
                zip.write(entry.getValue());
                zip.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    public static String sha1(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-1 unavailable", e);
        }
    }
}
