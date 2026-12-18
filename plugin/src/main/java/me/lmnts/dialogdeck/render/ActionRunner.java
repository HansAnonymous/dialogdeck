package me.lmnts.dialogdeck.render;

import me.lmnts.dialogdeck.model.DialogDef;
import me.lmnts.dialogdeck.model.Placeholders;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.logging.Level;

/**
 * Runs button and menu item actions. Shared by native dialogs and inventory
 * menus so both kinds behave the same. The open callback resolves an id to
 * whichever kind it is, which is what lets dialogs and menus open each other.
 */
public final class ActionRunner {
    private static final MiniMessage MINI = MiniMessage.miniMessage();

    private final Plugin plugin;
    private final BiConsumer<Player, String> open;

    public ActionRunner(Plugin plugin, BiConsumer<Player, String> open) {
        this.plugin = plugin;
        this.open = open;
    }

    /**
     * Runs actions in order. Close handling differs per kind, so the caller
     * passes what "close" means: closeDialog for dialogs, closeInventory for
     * menus.
     */
    public void run(Player player, List<DialogDef.Action> actions,
                    Map<String, String> inputValues, Runnable close, String context) {
        for (DialogDef.Action action : actions) {
            String value = Placeholders.substitute(action.value(), player.getName(),
                    player.getUniqueId(), inputValues);
            try {
                runOne(action.type(), value, player, close);
            } catch (RuntimeException e) {
                plugin.getLogger().log(Level.WARNING,
                        context + " action '" + action.type() + "' failed", e);
            }
        }
    }

    private void runOne(String type, String value, Player player, Runnable close) {
        switch (type) {
            // open is the generic form; open_dialog and open_menu are aliases
            // kept so older files and explicit intent both keep working.
            case "open", "open_dialog", "open_menu" -> open.accept(player, value.trim());
            case "player_command" -> Bukkit.dispatchCommand(player, stripSlash(value));
            case "console_command" -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), stripSlash(value));
            case "message" -> player.sendMessage(text(value));
            case "open_url" -> player.sendMessage(Component.text("Open: ")
                    .append(Component.text(value).clickEvent(ClickEvent.openUrl(value))));
            case "suggest_command" -> player.sendMessage(Component.text("Click to fill chat: " + withSlash(value))
                    .clickEvent(ClickEvent.suggestCommand(withSlash(value))));
            case "copy_to_clipboard" -> player.sendMessage(Component.text("Click to copy: " + value)
                    .clickEvent(ClickEvent.copyToClipboard(value)));
            case "sound" -> player.playSound(Sound.sound(Key.key(value), Sound.Source.MASTER, 1f, 1f));
            case "close" -> close.run();
            default -> plugin.getLogger().warning("Unknown action type: " + type);
        }
    }

    public static Component text(String miniMessage) {
        return MINI.deserialize(miniMessage == null ? "" : miniMessage);
    }

    public static Component text(String miniMessage, Player player) {
        String substituted = Placeholders.substitute(miniMessage, player.getName(),
                player.getUniqueId(), Map.of());
        return MINI.deserialize(substituted);
    }

    private String stripSlash(String command) {
        String trimmed = command.trim();
        return trimmed.startsWith("/") ? trimmed.substring(1) : trimmed;
    }

    static String withSlash(String command) {
        String trimmed = command.trim();
        return trimmed.startsWith("/") ? trimmed : "/" + trimmed;
    }
}
