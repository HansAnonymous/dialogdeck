package me.lmnts.dialogdeck.pack;

import me.lmnts.dialogdeck.DialogDeckPlugin;
import me.lmnts.dialogdeck.model.DialogDef;
import me.lmnts.dialogdeck.render.ActionRunner;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.resource.ResourcePackInfo;
import net.kyori.adventure.resource.ResourcePackRequest;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Owns the resource pack side: scanning assets, building pack.zip, sending
 * it to players, and drawing menu backgrounds into inventory titles.
 *
 * A background only renders when pack-url is configured, because without
 * the pack the glyph characters would show as boxes. Menus always fall
 * back to their plain title, so a missing asset or pack never breaks a
 * menu, it just looks vanilla.
 */
public final class PackService implements Listener {
    public static final Key GUI_FONT = Key.key("dialogdeck", "gui");

    private final DialogDeckPlugin plugin;
    private List<PackGlyphs.AssetImage> assets = List.of();
    private List<PackGlyphs.Glyph> glyphs = List.of();
    private final Set<String> warnedMissing = new HashSet<>();

    public PackService(DialogDeckPlugin plugin) {
        this.plugin = plugin;
    }

    public Path assetsFolder() {
        return plugin.getDataFolder().toPath().resolve("assets");
    }

    public Path packFile() {
        return plugin.getDataFolder().toPath().resolve("pack.zip");
    }

    /** Rescans assets and recomputes glyphs. Call after reloads and builds. */
    public List<String> refresh() {
        PackBuilder.ScanResult scan = PackBuilder.scan(assetsFolder());
        assets = scan.assets();
        glyphs = PackGlyphs.compute(assets, plugin.store().all().values());
        warnedMissing.clear();
        return scan.warnings();
    }

    public int assetCount() {
        return assets.size();
    }

    public String packUrl() {
        String url = plugin.getConfig().getString("pack-url", "");
        return url == null ? "" : url.trim();
    }

    /** Glyph for one exact variant, or null when the asset is unknown. */
    public PackGlyphs.Glyph glyph(String asset, int drawnWidth, int height, int ascent) {
        return PackGlyphs.find(glyphs, asset, drawnWidth, height, ascent);
    }

    public boolean hasAsset(String asset) {
        return assets.stream().anyMatch(a -> a.name().equals(asset));
    }

    /** Logs a missing asset warning once per asset until the next refresh. */
    public void warnMissing(String asset, String context) {
        if (warnedMissing.add(asset)) {
            plugin.getLogger().warning(context + " asset '" + asset + "' not found in "
                    + assetsFolder() + "; drawing without it. Add the PNG and run "
                    + "/dialogdeck pack build.");
        }
    }

    public boolean packConfigured() {
        return !packUrl().isEmpty();
    }

    /**
     * Builds pack.zip plus a pack.zip.sha1 sidecar. Returns a summary line,
     * or throws with the reason.
     */
    public PackBuilder.BuildResult build() throws IOException {
        List<String> warnings = refresh();
        for (String warning : warnings) {
            plugin.getLogger().warning("Pack: " + warning);
        }
        PackBuilder.BuildResult result =
                PackBuilder.build(assets, plugin.store().all().values());
        Files.createDirectories(packFile().getParent());
        for (String warning : result.warnings()) {
            plugin.getLogger().warning("Pack: " + warning);
        }
        Files.write(packFile(), result.zip());
        Files.writeString(packFile().resolveSibling("pack.zip.sha1"),
                result.sha1() + "  pack.zip\n", StandardCharsets.UTF_8);
        return result;
    }

    /** SHA-1 of the built pack.zip, or null if it has not been built. */
    public String builtSha1() {
        try {
            if (Files.exists(packFile())) {
                return PackBuilder.sha1(Files.readAllBytes(packFile()));
            }
        } catch (IOException e) {
            plugin.getLogger().warning("Could not hash pack.zip: " + e.getMessage());
        }
        return null;
    }

    /**
     * The inventory title for a menu: background glyph plus text title when
     * everything is in place, plain text title otherwise.
     */
    public Component title(Player player, DialogDef def) {
        Component plain = ActionRunner.text(def.title(), player);
        DialogDef.Background background = def.background();
        if (background == null || !packConfigured()) {
            return plain;
        }
        PackGlyphs.Glyph glyph = PackGlyphs.find(glyphs, assets, background);
        if (glyph == null) {
            if (warnedMissing.add(background.asset())) {
                plugin.getLogger().warning("Menu '" + def.id() + "' background asset '"
                        + background.asset() + "' not found in " + assetsFolder()
                        + "; showing plain title. Add the PNG and run /dialogdeck pack build.");
            }
            return plain;
        }
        int offsetX = background.offsetXOrDefault();
        Component title = Component.empty()
                .append(Component.text(PackGlyphs.shift(offsetX))
                        .font(GUI_FONT).color(NamedTextColor.WHITE))
                .append(Component.text(glyph.character())
                        .font(GUI_FONT).color(NamedTextColor.WHITE))
                // Move back so the text title starts at its usual 8px.
                .append(Component.text(PackGlyphs.shift(-(offsetX + glyph.advance())))
                        .font(GUI_FONT).color(NamedTextColor.WHITE));
        if (background.showTitleOrDefault()) {
            title = title.append(plain);
        }
        return title;
    }

    /** Sends the configured pack to a player. False when no pack-url is set. */
    public boolean send(Player player) {
        String url = packUrl();
        if (url.isEmpty()) {
            return false;
        }
        String hash = plugin.getConfig().getString("pack-sha1", "");
        hash = hash == null ? "" : hash.trim().toLowerCase();
        if (hash.isEmpty()) {
            String built = builtSha1();
            hash = built == null ? "" : built;
        }
        if (!hash.isEmpty() && !hash.matches("[0-9a-f]{40}")) {
            plugin.getLogger().warning("pack-sha1 is not a 40 character hex SHA-1, "
                    + "sending the pack without a hash.");
            hash = "";
        }
        // The id changes with the hash so an updated pack is a new pack to
        // the client instead of a cache hit on the old one.
        UUID id = UUID.nameUUIDFromBytes((url + "|" + hash).getBytes(StandardCharsets.UTF_8));
        ResourcePackRequest.Builder request = ResourcePackRequest.resourcePackRequest()
                .packs(ResourcePackInfo.resourcePackInfo(id, URI.create(url), hash))
                .required(plugin.getConfig().getBoolean("pack-required", false));
        String prompt = plugin.getConfig().getString("pack-prompt", "");
        if (prompt != null && !prompt.isBlank()) {
            request.prompt(ActionRunner.text(prompt));
        }
        player.sendResourcePacks(request.build());
        return true;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (!packConfigured()) {
            return;
        }
        Player player = event.getPlayer();
        // A short delay lets the client finish joining before the prompt.
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                send(player);
            }
        }, 20L);
    }
}
