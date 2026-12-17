package me.lmnts.dialogdeck.sync;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import me.lmnts.dialogdeck.DialogDeckPlugin;
import me.lmnts.dialogdeck.model.DialogDef;
import me.lmnts.dialogdeck.model.DialogValidator;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * Runs editor sync sessions: snapshot out through the relay, edited set back,
 * diff shown in game, nothing applied until an admin confirms.
 */
public final class EditorSessionManager {
    private final DialogDeckPlugin plugin;
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private final Map<String, Session> sessions = new ConcurrentHashMap<>();

    private static final class Session {
        final String id;
        final String key;
        final UUID owner; // null for console
        final long expiresAt;
        volatile String lastResult;
        volatile List<DialogDef> pending;
        volatile DialogDiff.Result pendingDiff;
        volatile BukkitTask task;

        Session(String id, String key, UUID owner, long expiresAt) {
            this.id = id;
            this.key = key;
            this.owner = owner;
            this.expiresAt = expiresAt;
        }
    }

    public EditorSessionManager(DialogDeckPlugin plugin) {
        this.plugin = plugin;
    }

    private String editorUrl() {
        return plugin.getConfig().getString("editor-url", "https://dialogdeck-nine.vercel.app")
                .replaceAll("/+$", "");
    }

    private RelayClient relay() {
        return new RelayClient(plugin.getConfig().getString(
                "relay-url", "https://dialogdeck-nine.vercel.app/api/relay"));
    }

    private int ttlMinutes() {
        return Math.max(1, Math.min(60, plugin.getConfig().getInt("session-ttl-minutes", 30)));
    }

    public void startSession(CommandSender sender) {
        String id = SyncCrypto.randomToken(16);
        String key = SyncCrypto.randomToken(32);
        UUID owner = sender instanceof Player player ? player.getUniqueId() : null;
        int ttl = ttlMinutes();
        String snapshotJson = payloadJson(new ArrayList<>(plugin.store().all().values()));

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                String ciphertext = SyncCrypto.encrypt(key, snapshotJson);
                relay().createSession(id, ciphertext, ttl);
            } catch (IOException | GeneralSecurityException e) {
                runSync(() -> sender.sendMessage(Component.text(
                        "Could not reach the relay: " + e.getMessage(), NamedTextColor.RED)));
                return;
            }
            Session session = new Session(id, key, owner,
                    System.currentTimeMillis() + ttl * 60_000L);
            sessions.put(id, session);
            long pollTicks = Math.max(1, plugin.getConfig().getInt("poll-seconds", 5)) * 20L;
            session.task = Bukkit.getScheduler().runTaskTimerAsynchronously(
                    plugin, () -> poll(session), pollTicks, pollTicks);

            // One fragment only: a second '#' is illegal in a URI and
            // Adventure's open_url validation rejects it.
            String link = editorUrl() + "/#/session/" + id + "?k=" + key;
            String relayUrl = plugin.getConfig().getString(
                    "relay-url", "https://dialogdeck-nine.vercel.app/api/relay")
                    .replaceAll("/+$", "");
            if (!relayUrl.equals(editorUrl() + "/api/relay")) {
                link += "&r=" + java.net.URLEncoder.encode(relayUrl, StandardCharsets.UTF_8);
            }
            String finalLink = link;
            runSync(() -> {
                sender.sendMessage(Component.text("Editor session ready (expires in "
                        + ttl + " minutes). The link is a credential, treat it like a password:",
                        NamedTextColor.GREEN));
                sender.sendMessage(Component.text(finalLink, NamedTextColor.AQUA)
                        .decorate(TextDecoration.UNDERLINED)
                        .clickEvent(ClickEvent.openUrl(finalLink)));
                sender.sendMessage(Component.text(
                        "Edit in the browser, Save to server, then confirm here with /dialogdeck apply.",
                        NamedTextColor.GRAY));
            });
        });
    }

    private void poll(Session session) {
        if (System.currentTimeMillis() > session.expiresAt) {
            endSession(session, true);
            notifyOwner(session, Component.text(
                    "Editor session expired. Run /dialogdeck editor for a fresh link.",
                    NamedTextColor.YELLOW));
            return;
        }
        RelayClient.SessionState state;
        try {
            state = relay().fetchSession(session.id);
        } catch (IOException e) {
            plugin.getLogger().warning("Relay poll failed: " + e.getMessage());
            return;
        }
        if (state == null) {
            endSession(session, false);
            return;
        }
        if (state.result() == null || state.result().equals(session.lastResult)) {
            return;
        }
        session.lastResult = state.result();
        List<DialogDef> incoming;
        try {
            String json = SyncCrypto.decrypt(session.key, state.result());
            incoming = parsePayload(json);
        } catch (GeneralSecurityException | RuntimeException e) {
            notifyOwner(session, Component.text(
                    "Editor sent a payload that could not be read: " + e.getMessage(),
                    NamedTextColor.RED));
            return;
        }
        List<String> problems = validateAll(incoming);
        if (!problems.isEmpty()) {
            notifyOwner(session, Component.text(
                    "Editor changes were rejected, nothing applied:", NamedTextColor.RED));
            for (String problem : problems) {
                notifyOwner(session, Component.text("  " + problem, NamedTextColor.RED));
            }
            return;
        }
        session.pending = incoming;
        session.pendingDiff = DialogDiff.between(plugin.store().all(), incoming);
        notifyOwner(session, Component.text(
                "Editor changes received. Review, then apply or discard:", NamedTextColor.GOLD));
        for (String line : session.pendingDiff.summaryLines()) {
            NamedTextColor color = line.startsWith("New console command")
                    ? NamedTextColor.RED : NamedTextColor.WHITE;
            notifyOwner(session, Component.text("  " + line, color));
        }
        notifyOwner(session, Component.text("[Apply]", NamedTextColor.GREEN)
                .decorate(TextDecoration.BOLD)
                .clickEvent(ClickEvent.runCommand("/dialogdeck apply " + session.id))
                .append(Component.text("  "))
                .append(Component.text("[Discard]", NamedTextColor.RED)
                        .decorate(TextDecoration.BOLD)
                        .clickEvent(ClickEvent.runCommand("/dialogdeck discard " + session.id))));
    }

    public void apply(CommandSender sender, String sessionId) {
        Session session = resolvePending(sender, sessionId);
        if (session == null) {
            return;
        }
        try {
            writeDialogs(session.pending);
        } catch (IOException e) {
            sender.sendMessage(Component.text(
                    "Could not write dialog files: " + e.getMessage(), NamedTextColor.RED));
            return;
        }
        var result = plugin.reloadDialogs();
        sender.sendMessage(Component.text("Applied. " + result.loaded() + " dialog(s) live.",
                NamedTextColor.GREEN));
        for (String error : result.errors()) {
            sender.sendMessage(Component.text("  " + error, NamedTextColor.RED));
        }
        endSession(session, true);
    }

    public void discard(CommandSender sender, String sessionId) {
        Session session = resolvePending(sender, sessionId);
        if (session == null) {
            return;
        }
        sender.sendMessage(Component.text("Discarded. Nothing changed.", NamedTextColor.YELLOW));
        endSession(session, true);
    }

    private Session resolvePending(CommandSender sender, String sessionId) {
        if (sessionId != null) {
            Session session = sessions.get(sessionId);
            if (session == null || session.pending == null) {
                sender.sendMessage(Component.text(
                        "No pending editor changes for that session.", NamedTextColor.RED));
                return null;
            }
            return session;
        }
        List<Session> pending = sessions.values().stream()
                .filter(s -> s.pending != null)
                .toList();
        if (pending.isEmpty()) {
            sender.sendMessage(Component.text(
                    "No pending editor changes. Run /dialogdeck editor to start a session.",
                    NamedTextColor.YELLOW));
            return null;
        }
        if (pending.size() > 1) {
            sender.sendMessage(Component.text(
                    "Several sessions have pending changes. Use /dialogdeck apply <session id>.",
                    NamedTextColor.YELLOW));
            return null;
        }
        return pending.get(0);
    }

    public List<String> pendingSessionIds() {
        return sessions.values().stream()
                .filter(s -> s.pending != null)
                .map(s -> s.id)
                .toList();
    }

    public void shutdown() {
        for (Session session : sessions.values()) {
            if (session.task != null) {
                session.task.cancel();
            }
        }
        sessions.clear();
    }

    private void endSession(Session session, boolean deleteFromRelay) {
        sessions.remove(session.id);
        if (session.task != null) {
            session.task.cancel();
        }
        if (deleteFromRelay) {
            Bukkit.getScheduler().runTaskAsynchronously(plugin,
                    () -> relay().deleteSession(session.id));
        }
    }

    private void writeDialogs(List<DialogDef> incoming) throws IOException {
        Path folder = plugin.dialogsFolder();
        Files.createDirectories(folder);
        Map<String, Path> fileById = new HashMap<>();
        try (Stream<Path> files = Files.list(folder)) {
            for (Path file : files.filter(p -> p.getFileName().toString().endsWith(".json")).toList()) {
                try {
                    DialogDef def = gson.fromJson(
                            Files.readString(file, StandardCharsets.UTF_8), DialogDef.class);
                    if (def != null && def.id() != null) {
                        fileById.putIfAbsent(def.id(), file);
                    }
                } catch (RuntimeException ignored) {
                    // Unreadable files are left alone; reload reports them.
                }
            }
        }
        Set<String> incomingIds = new HashSet<>();
        for (DialogDef def : incoming) {
            incomingIds.add(def.id());
            Path target = fileById.getOrDefault(def.id(), folder.resolve(def.id() + ".json"));
            Files.writeString(target, gson.toJson(def) + "\n", StandardCharsets.UTF_8);
        }
        for (Map.Entry<String, Path> entry : fileById.entrySet()) {
            if (!incomingIds.contains(entry.getKey())) {
                Files.deleteIfExists(entry.getValue());
            }
        }
    }

    private String payloadJson(List<DialogDef> dialogs) {
        JsonObject payload = new JsonObject();
        payload.addProperty("version", 1);
        JsonArray array = new JsonArray();
        for (DialogDef def : dialogs) {
            array.add(gson.toJsonTree(def));
        }
        payload.add("dialogs", array);
        return gson.toJson(payload);
    }

    private List<DialogDef> parsePayload(String json) {
        JsonObject payload = gson.fromJson(json, JsonObject.class);
        List<DialogDef> dialogs = new ArrayList<>();
        for (JsonElement element : payload.getAsJsonArray("dialogs")) {
            dialogs.add(gson.fromJson(element, DialogDef.class));
        }
        return dialogs;
    }

    private List<String> validateAll(List<DialogDef> dialogs) {
        List<String> problems = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (DialogDef def : dialogs) {
            if (def == null) {
                problems.add("a dialog was empty");
                continue;
            }
            if (!seen.add(def.id())) {
                problems.add("duplicate dialog id '" + def.id() + "'");
            }
            for (String problem : DialogValidator.validate(def)) {
                problems.add(def.id() + ": " + problem);
            }
        }
        return problems;
    }

    private void notifyOwner(Session session, Component message) {
        runSync(() -> {
            if (session.owner != null) {
                Player player = Bukkit.getPlayer(session.owner);
                if (player != null) {
                    player.sendMessage(message);
                    return;
                }
            }
            Bukkit.getConsoleSender().sendMessage(message);
        });
    }

    private void runSync(Runnable runnable) {
        Bukkit.getScheduler().runTask(plugin, runnable);
    }
}
