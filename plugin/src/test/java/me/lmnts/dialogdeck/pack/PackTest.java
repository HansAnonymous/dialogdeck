package me.lmnts.dialogdeck.pack;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.lmnts.dialogdeck.model.DialogDef;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PackTest {

    private DialogDef menu(String id, DialogDef.Background background) {
        return new DialogDef(id, "Menu", null, "inventory", null, null, null, null,
                List.of(), List.of(), List.of(), null, 3, null, List.of(), background, null, List.of());
    }

    private Path writePng(Path folder, String name, int width, int height) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                image.setRGB(x, y, 0xFF223344);
            }
        }
        Path file = folder.resolve(name + ".png");
        ImageIO.write(image, "png", file.toFile());
        return file;
    }

    private Map<String, byte[]> unzip(byte[] zip) throws Exception {
        Map<String, byte[]> entries = new java.util.TreeMap<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                entries.put(entry.getName(), in.readAllBytes());
            }
        }
        return entries;
    }

    @Test
    void buildProducesPackWithFontAndTextures(@TempDir Path assets) throws Exception {
        writePng(assets, "hub", 176, 168);
        writePng(assets, "shop", 176, 222);
        PackBuilder.ScanResult scan = PackBuilder.scan(assets);
        assertEquals(List.of(), scan.warnings());
        assertEquals(2, scan.assets().size());

        PackBuilder.BuildResult result = PackBuilder.build(scan.assets(),
                List.of(menu("menu", new DialogDef.Background("hub", null, null, null, null))));
        Map<String, byte[]> entries = unzip(result.zip());
        assertEquals(List.of(
                "assets/dialogdeck/font/gui.json",
                "assets/dialogdeck/textures/gui/hub.png",
                "assets/dialogdeck/textures/gui/shop.png",
                "pack.mcmeta"), List.copyOf(entries.keySet()));

        JsonObject mcmeta = JsonParser.parseString(
                new String(entries.get("pack.mcmeta"), StandardCharsets.UTF_8)).getAsJsonObject();
        JsonObject pack = mcmeta.getAsJsonObject("pack");
        assertEquals(97, pack.get("pack_format").getAsInt());
        assertEquals(97, pack.getAsJsonArray("min_format").get(0).getAsInt());
        assertEquals(1, pack.getAsJsonArray("min_format").get(1).getAsInt());
        assertEquals(97, pack.getAsJsonArray("max_format").get(0).getAsInt());
        assertEquals(1, pack.getAsJsonArray("max_format").get(1).getAsInt());

        JsonObject font = JsonParser.parseString(new String(
                entries.get("assets/dialogdeck/font/gui.json"), StandardCharsets.UTF_8))
                .getAsJsonObject();
        var providers = font.getAsJsonArray("providers");
        // One space provider plus one bitmap per asset (default variants).
        assertEquals(3, providers.size());
        JsonObject space = providers.get(0).getAsJsonObject();
        assertEquals("space", space.get("type").getAsString());
        assertEquals(20, space.getAsJsonObject("advances").size());
        JsonObject hub = providers.get(1).getAsJsonObject();
        assertEquals("bitmap", hub.get("type").getAsString());
        assertEquals("dialogdeck:gui/hub.png", hub.get("file").getAsString());
        assertEquals(13, hub.get("ascent").getAsInt());
        assertEquals(168, hub.get("height").getAsInt());
        assertEquals("\uE100", hub.getAsJsonArray("chars").get(0).getAsString());
    }

    @Test
    void buildIsDeterministic(@TempDir Path assets) throws Exception {
        writePng(assets, "hub", 176, 168);
        var definitions = List.of(
                menu("menu", new DialogDef.Background("hub", null, 4, 100, null)));
        PackBuilder.BuildResult first =
                PackBuilder.build(PackBuilder.scan(assets).assets(), definitions);
        PackBuilder.BuildResult second =
                PackBuilder.build(PackBuilder.scan(assets).assets(), definitions);
        assertEquals(first.sha1(), second.sha1());
        assertEquals(40, first.sha1().length());
        // Default variant plus the menu's height/offset variant.
        assertEquals(2, first.glyphCount());
    }

    @Test
    void codepointsAreStableForSameAssetSet(@TempDir Path assets) throws Exception {
        writePng(assets, "beta", 176, 168);
        writePng(assets, "alpha", 176, 168);
        List<PackGlyphs.AssetImage> scanned = PackBuilder.scan(assets).assets();
        List<PackGlyphs.Glyph> first = PackGlyphs.compute(scanned, List.of());
        List<PackGlyphs.Glyph> second = PackGlyphs.compute(scanned, List.of());
        assertEquals(first, second);
        // Sorted by name regardless of file creation order.
        assertEquals("alpha", first.get(0).asset());
        assertEquals(0xE100, first.get(0).codepoint());
        assertEquals("beta", first.get(1).asset());
        assertEquals(0xE101, first.get(1).codepoint());
        assertEquals(176, first.get(0).drawnWidth());
        assertEquals(177, first.get(0).advance());
    }

    @Test
    void shiftComposesBinarySteps() {
        assertEquals("", PackGlyphs.shift(0));
        assertEquals(1, PackGlyphs.shift(-8).length());
        for (int pixels : new int[]{-185, -8, 1, 37, 256, 1023, -1023}) {
            String shift = PackGlyphs.shift(pixels);
            int total = shift.codePoints()
                    .map(cp -> PackGlyphs.spaceAdvances().get(cp))
                    .sum();
            assertEquals(pixels, total, "shift " + pixels);
        }
    }

    @Test
    void scanSkipsBadNamesAndNonPngs(@TempDir Path assets) throws Exception {
        writePng(assets, "good_one", 16, 16);
        writePng(assets, "Bad Name", 16, 16);
        Files.writeString(assets.resolve("broken.png"), "not a png");
        Files.writeString(assets.resolve("notes.txt"), "ignored");
        PackBuilder.ScanResult scan = PackBuilder.scan(assets);
        assertEquals(1, scan.assets().size());
        assertEquals("good_one", scan.assets().get(0).name());
        assertEquals(2, scan.warnings().size());
    }

    @Test
    void findResolvesVariantAndMissingAsset(@TempDir Path assets) throws Exception {
        writePng(assets, "hub", 176, 168);
        List<PackGlyphs.AssetImage> scanned = PackBuilder.scan(assets).assets();
        DialogDef.Background custom = new DialogDef.Background("hub", null, 4, 100, null);
        List<PackGlyphs.Glyph> glyphs =
                PackGlyphs.compute(scanned, List.of(menu("menu", custom)));
        PackGlyphs.Glyph glyph = PackGlyphs.find(glyphs, scanned, custom);
        assertNotNull(glyph);
        assertEquals(100, glyph.height());
        assertEquals(9, glyph.ascent());
        assertNull(PackGlyphs.find(glyphs, scanned,
                new DialogDef.Background("missing", null, null, null, null)));
    }

    @Test
    void shippedExampleAssetDecodesToPng() throws Exception {
        String base64 = Files.readString(
                Path.of("src/main/resources/assets/example_hub.png.b64"));
        byte[] png = Base64.getMimeDecoder().decode(base64);
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
        assertNotNull(image);
        // Full chest size for the 3 row example menu.
        assertEquals(176, image.getWidth());
        assertEquals(168, image.getHeight());
        assertTrue(png.length < 100_000);
    }

    private DialogDef drawn() {
        return new DialogDef("drawn", "Drawn", null, "drawn", 3, null, null, null,
                List.of(), List.of(), List.of(), null, null, null, List.of(), null,
                new DialogDef.Canvas(256, 144, "hub"),
                List.of(new DialogDef.Element("image", "badge", 18, 86, 34, 34, null),
                        new DialogDef.Element("text", null, 12, 10, null, null, "Hub")));
    }

    @Test
    void drawnVariantsAreDeterministicWithDerivedTextures(@TempDir Path assets) throws Exception {
        writePng(assets, "hub", 256, 144);
        writePng(assets, "badge", 64, 64);
        List<PackGlyphs.AssetImage> scanned = PackBuilder.scan(assets).assets();
        List<PackGlyphs.Glyph> glyphs = PackGlyphs.compute(scanned, List.of(drawn()));
        // Background stretches over the canvas: ascent = canvas height.
        PackGlyphs.Glyph background = PackGlyphs.find(glyphs, "hub", 256, 144, 144);
        assertNotNull(background);
        // Floating element: ascent = canvasHeight - y = 58, above its height,
        // so the provider height rises and the texture is derived/padded.
        PackGlyphs.Glyph badge = PackGlyphs.find(glyphs, "badge", 34, 34, 58);
        assertNotNull(badge);
        assertEquals(58, badge.providerHeight());
        assertTrue(badge.derived());
        assertEquals(glyphs, PackGlyphs.compute(scanned, List.of(drawn())));

        PackBuilder.BuildResult first = PackBuilder.build(scanned, List.of(drawn()));
        PackBuilder.BuildResult second = PackBuilder.build(scanned, List.of(drawn()));
        assertEquals(first.sha1(), second.sha1());
        Map<String, byte[]> entries = unzip(first.zip());
        assertTrue(entries.containsKey(
                "assets/dialogdeck/textures/gui/badge__w34_h34_a58.png"), entries.keySet().toString());
        BufferedImage derived = ImageIO.read(new ByteArrayInputStream(
                entries.get("assets/dialogdeck/textures/gui/badge__w34_h34_a58.png")));
        assertNotNull(derived);
        // Image occupies the top 34/58 of the padded texture.
        assertEquals(64, derived.getWidth());
        assertTrue(derived.getHeight() > 64);
        JsonObject font = JsonParser.parseString(new String(
                entries.get("assets/dialogdeck/font/gui.json"), StandardCharsets.UTF_8))
                .getAsJsonObject();
        boolean sawBadge = false;
        for (var provider : font.getAsJsonArray("providers")) {
            JsonObject entry = provider.getAsJsonObject();
            if ("dialogdeck:gui/badge__w34_h34_a58.png".equals(
                    entry.has("file") ? entry.get("file").getAsString() : "")) {
                sawBadge = true;
                assertEquals(58, entry.get("ascent").getAsInt());
                assertEquals(58, entry.get("height").getAsInt());
            }
        }
        assertTrue(sawBadge);
    }

    @Test
    void shippedDrawnExampleAssetDecodesToPng() throws Exception {
        String base64 = Files.readString(
                Path.of("src/main/resources/assets/drawn_example.png.b64"));
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(
                Base64.getMimeDecoder().decode(base64)));
        assertNotNull(image);
        assertEquals(256, image.getWidth());
        assertEquals(144, image.getHeight());
    }
}
