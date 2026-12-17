package me.lmnts.dialogdeck;

import me.lmnts.dialogdeck.command.DialogDeckCommand;
import me.lmnts.dialogdeck.model.DialogDef;
import me.lmnts.dialogdeck.render.DialogRenderer;
import me.lmnts.dialogdeck.render.MenuRenderer;
import me.lmnts.dialogdeck.sync.EditorSessionManager;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public final class DialogDeckPlugin extends JavaPlugin {
    private static final List<String> EXAMPLES = List.of(
            "welcome.json", "warps.json", "rules.json", "settings.json", "menu.json");

    private final DialogStore store = new DialogStore();
    private DialogRenderer renderer;
    private MenuRenderer menus;
    private EditorSessionManager sessions;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        sessions = new EditorSessionManager(this);
        renderer = new DialogRenderer(this, (player, id) -> open(player, id));
        menus = new MenuRenderer(this, (player, id) -> open(player, id));
        getServer().getPluginManager().registerEvents(menus, this);
        saveExamples();
        DialogStore.LoadResult result = reloadDialogs();
        getLogger().info("Loaded " + result.loaded() + " dialog(s).");
        DialogDeckCommand command = new DialogDeckCommand(this);
        var pluginCommand = getCommand("dialogdeck");
        if (pluginCommand != null) {
            pluginCommand.setExecutor(command);
            pluginCommand.setTabCompleter(command);
        }
    }

    @Override
    public void onDisable() {
        if (sessions != null) {
            sessions.shutdown();
        }
    }

    public DialogStore store() {
        return store;
    }

    public EditorSessionManager sessions() {
        return sessions;
    }

    public Path dialogsFolder() {
        return getDataFolder().toPath().resolve("dialogs");
    }

    public DialogStore.LoadResult reloadDialogs() {
        DialogStore.LoadResult result = store.load(dialogsFolder());
        for (String error : result.errors()) {
            getLogger().warning(error);
        }
        return result;
    }

    /**
     * Opens a dialog or inventory menu for a player if it exists and the
     * player may see it. Returns false when the id is missing or permission
     * is lacking. This is the one entry point behind the open action, so
     * dialogs and menus can open each other freely.
     */
    public boolean open(Player player, String id) {
        DialogDef def = store.get(id);
        if (def == null) {
            return false;
        }
        if (def.permission() != null && !def.permission().isBlank()
                && !player.hasPermission(def.permission())) {
            return false;
        }
        if (def.isMenu()) {
            menus.show(player, def);
        } else {
            renderer.show(player, def);
        }
        return true;
    }

    private void saveExamples() {
        Path folder = dialogsFolder();
        try {
            Files.createDirectories(folder);
            for (String example : EXAMPLES) {
                Path target = folder.resolve(example);
                if (Files.exists(target)) {
                    continue;
                }
                try (InputStream in = getResource("dialogs/" + example)) {
                    if (in != null) {
                        Files.copy(in, target);
                    }
                }
            }
        } catch (IOException e) {
            getLogger().warning("Could not create example dialogs: " + e.getMessage());
        }
    }
}
