package me.lmnts.dialogdeck;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import me.lmnts.dialogdeck.model.DialogDef;
import me.lmnts.dialogdeck.model.DialogValidator;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Loads dialog JSON files from a folder. Bad files are reported and skipped,
 * the rest still load.
 */
public final class DialogStore {
    private final Gson gson = new GsonBuilder().create();
    private Map<String, DialogDef> dialogs = Map.of();

    public record LoadResult(int loaded, List<String> errors) {
    }

    public LoadResult load(Path folder) {
        Map<String, DialogDef> loaded = new LinkedHashMap<>();
        List<String> errors = new ArrayList<>();
        if (Files.isDirectory(folder)) {
            try (Stream<Path> files = Files.list(folder)) {
                List<Path> jsonFiles = files
                        .filter(p -> p.getFileName().toString().endsWith(".json"))
                        .sorted()
                        .toList();
                for (Path file : jsonFiles) {
                    loadFile(file, loaded, errors);
                }
            } catch (IOException e) {
                errors.add("could not read dialog folder " + folder + ": " + e.getMessage());
            }
        }
        dialogs = Map.copyOf(loaded);
        return new LoadResult(loaded.size(), errors);
    }

    private void loadFile(Path file, Map<String, DialogDef> loaded, List<String> errors) {
        String name = file.getFileName().toString();
        DialogDef def;
        try {
            String json = Files.readString(file, StandardCharsets.UTF_8);
            def = gson.fromJson(json, DialogDef.class);
        } catch (IOException | JsonSyntaxException e) {
            errors.add(name + ": " + e.getMessage());
            return;
        }
        List<String> problems = DialogValidator.validate(def);
        if (!problems.isEmpty()) {
            for (String problem : problems) {
                errors.add(name + ": " + problem);
            }
            return;
        }
        if (loaded.putIfAbsent(def.id(), def) != null) {
            errors.add(name + ": duplicate dialog id '" + def.id() + "'");
        }
    }

    public DialogDef get(String id) {
        return dialogs.get(id);
    }

    public Map<String, DialogDef> all() {
        return dialogs;
    }
}
