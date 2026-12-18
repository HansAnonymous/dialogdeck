package me.lmnts.dialogdeck.command;

import me.lmnts.dialogdeck.DialogDeckPlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

public final class DialogDeckCommand implements CommandExecutor, TabCompleter {
    private final DialogDeckPlugin plugin;

    public DialogDeckCommand(DialogDeckPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (args.length == 0) {
            usage(sender);
            return true;
        }
        switch (args[0].toLowerCase()) {
            case "open" -> open(sender, args);
            case "list" -> list(sender);
            case "reload" -> reload(sender);
            case "editor" -> editor(sender);
            case "apply" -> apply(sender, args);
            case "discard" -> discard(sender, args);
            case "pack" -> pack(sender, args);
            default -> usage(sender);
        }
        return true;
    }

    private void open(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(Component.text("Usage: /dialogdeck open <id> [player]", NamedTextColor.YELLOW));
            return;
        }
        Player target;
        if (args.length >= 3) {
            if (!sender.hasPermission("dialogdeck.open.others")) {
                sender.sendMessage(Component.text("You cannot open dialogs for other players.", NamedTextColor.RED));
                return;
            }
            target = Bukkit.getPlayerExact(args[2]);
            if (target == null) {
                sender.sendMessage(Component.text("Player not online: " + args[2], NamedTextColor.RED));
                return;
            }
        } else if (sender instanceof Player player) {
            target = player;
        } else {
            sender.sendMessage(Component.text("Console needs a player: /dialogdeck open <id> <player>",
                    NamedTextColor.YELLOW));
            return;
        }
        if (!plugin.open(target, args[1])) {
            sender.sendMessage(Component.text("No dialog or menu with id '" + args[1]
                    + "', or " + target.getName() + " lacks permission for it.", NamedTextColor.RED));
        }
    }

    private void list(CommandSender sender) {
        var entries = plugin.store().all().values().stream()
                .sorted(java.util.Comparator.comparing(me.lmnts.dialogdeck.model.DialogDef::id))
                .map(def -> def.id() + " (" + def.type() + ")")
                .toList();
        if (entries.isEmpty()) {
            sender.sendMessage(Component.text("No dialogs loaded. Add JSON files to plugins/DialogDeck/dialogs/ "
                    + "and run /dialogdeck reload.", NamedTextColor.YELLOW));
            return;
        }
        sender.sendMessage(Component.text("Dialogs and menus (" + entries.size() + "): "
                + String.join(", ", entries), NamedTextColor.GREEN));
    }

    private void reload(CommandSender sender) {
        if (!sender.hasPermission("dialogdeck.admin")) {
            sender.sendMessage(Component.text("You need dialogdeck.admin to reload.", NamedTextColor.RED));
            return;
        }
        var result = plugin.reloadDialogs();
        sender.sendMessage(Component.text("Loaded " + result.loaded() + " dialog(s).",
                result.errors().isEmpty() ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
        for (String error : result.errors()) {
            sender.sendMessage(Component.text("  " + error, NamedTextColor.RED));
        }
    }

    private void editor(CommandSender sender) {
        if (!sender.hasPermission("dialogdeck.admin")) {
            sender.sendMessage(Component.text("You need dialogdeck.admin to start an editor session.",
                    NamedTextColor.RED));
            return;
        }
        sender.sendMessage(Component.text("Creating editor session...", NamedTextColor.GRAY));
        plugin.sessions().startSession(sender);
    }

    private void apply(CommandSender sender, String[] args) {
        if (!sender.hasPermission("dialogdeck.admin")) {
            sender.sendMessage(Component.text("You need dialogdeck.admin to apply editor changes.",
                    NamedTextColor.RED));
            return;
        }
        plugin.sessions().apply(sender, args.length >= 2 ? args[1] : null);
    }

    private void discard(CommandSender sender, String[] args) {
        if (!sender.hasPermission("dialogdeck.admin")) {
            sender.sendMessage(Component.text("You need dialogdeck.admin to discard editor changes.",
                    NamedTextColor.RED));
            return;
        }
        plugin.sessions().discard(sender, args.length >= 2 ? args[1] : null);
    }

    private void pack(CommandSender sender, String[] args) {
        if (!sender.hasPermission("dialogdeck.admin")) {
            sender.sendMessage(Component.text("You need dialogdeck.admin to manage the pack.",
                    NamedTextColor.RED));
            return;
        }
        String sub = args.length >= 2 ? args[1].toLowerCase() : "";
        switch (sub) {
            case "build" -> packBuild(sender);
            case "send" -> packSend(sender, args);
            case "info" -> packInfo(sender);
            default -> sender.sendMessage(Component.text(
                    "Usage: /dialogdeck pack <build|send [player]|info>", NamedTextColor.YELLOW));
        }
    }

    private void packBuild(CommandSender sender) {
        try {
            var result = plugin.pack().build();
            sender.sendMessage(Component.text("Built " + plugin.pack().packFile()
                    + " from " + result.assetCount() + " asset(s), "
                    + result.glyphCount() + " glyph(s).", NamedTextColor.GREEN));
            sender.sendMessage(Component.text("SHA-1: " + result.sha1(), NamedTextColor.GREEN));
            sender.sendMessage(Component.text("Host pack.zip at a static HTTPS URL, set "
                    + "pack-url and pack-sha1 in config.yml, then /dialogdeck reload and "
                    + "/dialogdeck pack send.", NamedTextColor.GRAY));
        } catch (java.io.IOException e) {
            sender.sendMessage(Component.text("Pack build failed: " + e.getMessage(),
                    NamedTextColor.RED));
        }
    }

    private void packSend(CommandSender sender, String[] args) {
        Player target;
        if (args.length >= 3) {
            target = Bukkit.getPlayerExact(args[2]);
            if (target == null) {
                sender.sendMessage(Component.text("Player not online: " + args[2],
                        NamedTextColor.RED));
                return;
            }
        } else if (sender instanceof Player player) {
            target = player;
        } else {
            sender.sendMessage(Component.text("Console needs a player: "
                    + "/dialogdeck pack send <player>", NamedTextColor.YELLOW));
            return;
        }
        if (plugin.pack().send(target)) {
            sender.sendMessage(Component.text("Sent resource pack to " + target.getName() + ".",
                    NamedTextColor.GREEN));
        } else {
            sender.sendMessage(Component.text("No pack-url configured in config.yml; "
                    + "nothing sent.", NamedTextColor.YELLOW));
        }
    }

    private void packInfo(CommandSender sender) {
        var pack = plugin.pack();
        String sha1 = pack.builtSha1();
        sender.sendMessage(Component.text("Assets: " + pack.assetCount() + " in "
                + pack.assetsFolder(), NamedTextColor.GREEN));
        sender.sendMessage(Component.text("Built pack: " + pack.packFile()
                + (sha1 == null ? " (not built yet, run /dialogdeck pack build)"
                        : " SHA-1 " + sha1), NamedTextColor.GREEN));
        sender.sendMessage(Component.text("pack-url: "
                + (pack.packConfigured() ? pack.packUrl() : "(not set, backgrounds disabled)"),
                NamedTextColor.GREEN));
    }

    private void usage(CommandSender sender) {
        sender.sendMessage(Component.text(
                "DialogDeck: /dialogdeck open <id> [player] | list | reload | editor | apply | discard | pack",
                NamedTextColor.GOLD));
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] args) {
        if (args.length == 1) {
            return filter(List.of("open", "list", "reload", "editor", "apply", "discard", "pack"), args[0]);
        }
        if (args.length == 2 && (args[0].equalsIgnoreCase("apply")
                || args[0].equalsIgnoreCase("discard"))) {
            return filter(plugin.sessions().pendingSessionIds(), args[1]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("open")) {
            return filter(new ArrayList<>(plugin.store().all().keySet()), args[1]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("pack")) {
            return filter(List.of("build", "send", "info"), args[1]);
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("pack")
                && args[1].equalsIgnoreCase("send")) {
            return null; // default player name completion
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("open")) {
            return null; // default player name completion
        }
        return List.of();
    }

    private List<String> filter(List<String> options, String prefix) {
        return options.stream()
                .filter(o -> o.toLowerCase().startsWith(prefix.toLowerCase()))
                .sorted()
                .toList();
    }
}
