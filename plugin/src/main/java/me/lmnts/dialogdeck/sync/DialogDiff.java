package me.lmnts.dialogdeck.sync;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import me.lmnts.dialogdeck.model.DialogDef;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Compares the dialogs on the server with a set coming back from the editor.
 * Console command actions get called out separately, because editing dialogs
 * is effectively console access and the admin confirming the apply should
 * see exactly that part of the change.
 */
public final class DialogDiff {
    private static final Gson GSON = new GsonBuilder().create();

    public record Result(
            List<String> added,
            List<String> removed,
            List<String> changed,
            List<String> newConsoleCommands) {

        public boolean isEmpty() {
            return added.isEmpty() && removed.isEmpty() && changed.isEmpty();
        }

        public List<String> summaryLines() {
            List<String> lines = new ArrayList<>();
            if (!added.isEmpty()) {
                lines.add("Added: " + String.join(", ", added));
            }
            if (!removed.isEmpty()) {
                lines.add("Removed: " + String.join(", ", removed));
            }
            if (!changed.isEmpty()) {
                lines.add("Changed: " + String.join(", ", changed));
            }
            if (lines.isEmpty()) {
                lines.add("No changes.");
            }
            for (String command : newConsoleCommands) {
                lines.add("New console command: " + command);
            }
            return lines;
        }
    }

    private DialogDiff() {
    }

    public static Result between(Map<String, DialogDef> current, List<DialogDef> incoming) {
        Map<String, DialogDef> next = new LinkedHashMap<>();
        for (DialogDef def : incoming) {
            next.put(def.id(), def);
        }
        List<String> added = new ArrayList<>();
        List<String> changed = new ArrayList<>();
        for (Map.Entry<String, DialogDef> entry : next.entrySet()) {
            DialogDef before = current.get(entry.getKey());
            if (before == null) {
                added.add(entry.getKey());
            } else if (!GSON.toJson(before).equals(GSON.toJson(entry.getValue()))) {
                changed.add(entry.getKey());
            }
        }
        List<String> removed = new ArrayList<>();
        for (String id : current.keySet()) {
            if (!next.containsKey(id)) {
                removed.add(id);
            }
        }
        added.sort(null);
        removed.sort(null);
        changed.sort(null);

        TreeSet<String> beforeCommands = consoleCommands(current.values());
        TreeSet<String> afterCommands = consoleCommands(next.values());
        afterCommands.removeAll(beforeCommands);

        return new Result(added, removed, changed, List.copyOf(afterCommands));
    }

    private static TreeSet<String> consoleCommands(Iterable<DialogDef> defs) {
        TreeSet<String> commands = new TreeSet<>();
        for (DialogDef def : defs) {
            List<DialogDef.Button> buttons = new ArrayList<>(def.buttons());
            if (def.exitButton() != null) {
                buttons.add(def.exitButton());
            }
            for (DialogDef.Button button : buttons) {
                collect(def, button.actions(), commands);
            }
            for (DialogDef.SlotItem item : def.slots()) {
                collect(def, item.actions(), commands);
                collect(def, item.rightActions(), commands);
                collect(def, item.shiftActions(), commands);
            }
        }
        return commands;
    }

    private static void collect(DialogDef def, List<DialogDef.Action> actions,
                                TreeSet<String> commands) {
        for (DialogDef.Action action : actions) {
            if ("console_command".equals(action.type()) && action.value() != null) {
                commands.add(def.id() + ": " + action.value());
            }
        }
    }
}
