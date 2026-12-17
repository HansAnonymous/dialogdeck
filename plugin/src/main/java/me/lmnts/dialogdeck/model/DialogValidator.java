package me.lmnts.dialogdeck.model;

import org.bukkit.Material;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Validates a dialog definition and returns human readable errors.
 * An empty list means the dialog is safe to render.
 */
public final class DialogValidator {
    private static final Pattern ID = Pattern.compile("[a-z0-9][a-z0-9/_-]*");
    private static final Pattern INPUT_KEY = Pattern.compile("[A-Za-z0-9_]+");
    private static final Set<String> TYPES = Set.of("notice", "confirmation", "multi_action");
    private static final Set<String> AFTER_ACTIONS = Set.of("close", "none", "wait_for_response");
    private static final Set<String> BODY_TYPES = Set.of("text", "item");
    private static final Set<String> INPUT_TYPES = Set.of("text", "bool", "single_option", "number_range");
    private static final Set<String> ACTION_TYPES = Set.of(
            "open_dialog", "player_command", "console_command", "message",
            "open_url", "suggest_command", "copy_to_clipboard", "sound", "close");

    private DialogValidator() {
    }

    public static List<String> validate(DialogDef def) {
        List<String> errors = new ArrayList<>();
        if (def == null) {
            return List.of("dialog is empty");
        }
        if (def.id() == null || !ID.matcher(def.id()).matches()) {
            errors.add("id must be lowercase letters, digits, -, _ or /, starting with a letter or digit");
        }
        if (def.title() == null || def.title().isBlank()) {
            errors.add("title is required");
        }
        if (!TYPES.contains(def.type())) {
            errors.add("type must be one of " + TYPES + ", got '" + def.type() + "'");
        }
        if (!AFTER_ACTIONS.contains(def.afterActionOrDefault())) {
            errors.add("afterAction must be one of " + AFTER_ACTIONS);
        }
        if (def.columns() != null && (def.columns() < 1 || def.columns() > 4)) {
            errors.add("columns must be between 1 and 4");
        }
        switch (def.type()) {
            case "confirmation" -> {
                if (def.buttons().size() != 2) {
                    errors.add("confirmation dialogs need exactly 2 buttons, got " + def.buttons().size());
                }
            }
            case "notice" -> {
                if (def.buttons().size() > 1) {
                    errors.add("notice dialogs allow at most 1 button, got " + def.buttons().size());
                }
            }
            default -> {
                if (def.buttons().isEmpty() && def.exitButton() == null) {
                    errors.add("multi_action dialogs need at least 1 button or an exitButton");
                }
            }
        }
        for (DialogDef.Body body : def.body()) {
            validateBody(body, errors);
        }
        Set<String> inputKeys = new HashSet<>();
        for (DialogDef.Input input : def.inputs()) {
            validateInput(input, inputKeys, errors);
        }
        for (DialogDef.Button button : def.buttons()) {
            validateButton(button, errors);
        }
        if (def.exitButton() != null) {
            validateButton(def.exitButton(), errors);
        }
        return errors;
    }

    private static void validateBody(DialogDef.Body body, List<String> errors) {
        if (body.type() == null || !BODY_TYPES.contains(body.type())) {
            errors.add("body type must be one of " + BODY_TYPES + ", got '" + body.type() + "'");
            return;
        }
        if (body.type().equals("text") && (body.text() == null || body.text().isBlank())) {
            errors.add("text body needs text");
        }
        if (body.type().equals("item")) {
            if (body.material() == null || Material.matchMaterial(body.material()) == null) {
                errors.add("item body has unknown material '" + body.material() + "'");
            }
            if (body.amount() != null && (body.amount() < 1 || body.amount() > 64)) {
                errors.add("item amount must be between 1 and 64");
            }
        }
        if (body.width() != null && (body.width() < 1 || body.width() > 1024)) {
            errors.add("body width must be between 1 and 1024");
        }
    }

    private static void validateInput(DialogDef.Input input, Set<String> seenKeys, List<String> errors) {
        if (input.key() == null || !INPUT_KEY.matcher(input.key()).matches()) {
            errors.add("input key must be letters, digits or _, got '" + input.key() + "'");
        } else if (!seenKeys.add(input.key())) {
            errors.add("duplicate input key '" + input.key() + "'");
        }
        if (input.label() == null || input.label().isBlank()) {
            errors.add("input '" + input.key() + "' needs a label");
        }
        if (input.type() == null || !INPUT_TYPES.contains(input.type())) {
            errors.add("input '" + input.key() + "' type must be one of " + INPUT_TYPES);
            return;
        }
        switch (input.type()) {
            case "text" -> {
                if (input.maxLength() != null && input.maxLength() < 1) {
                    errors.add("input '" + input.key() + "' maxLength must be positive");
                }
                if (input.initial() != null && input.maxLength() != null
                        && input.initial().length() > input.maxLength()) {
                    errors.add("input '" + input.key() + "' initial value is longer than maxLength");
                }
            }
            case "single_option" -> {
                if (input.options().isEmpty()) {
                    errors.add("input '" + input.key() + "' needs at least one option");
                }
                Set<String> optionIds = new HashSet<>();
                for (DialogDef.Option option : input.options()) {
                    if (option.id() == null || option.id().isBlank()) {
                        errors.add("input '" + input.key() + "' has an option with no id");
                    } else if (!optionIds.add(option.id())) {
                        errors.add("input '" + input.key() + "' has duplicate option id '" + option.id() + "'");
                    }
                }
            }
            case "number_range" -> {
                if (input.min() == null || input.max() == null) {
                    errors.add("input '" + input.key() + "' needs min and max");
                } else {
                    if (input.min() >= input.max()) {
                        errors.add("input '" + input.key() + "' min must be less than max");
                    }
                    if (input.initialNumber() != null
                            && (input.initialNumber() < input.min() || input.initialNumber() > input.max())) {
                        errors.add("input '" + input.key() + "' initial value is outside min..max");
                    }
                }
                if (input.step() != null && input.step() <= 0) {
                    errors.add("input '" + input.key() + "' step must be positive");
                }
            }
            default -> {
                // bool needs nothing extra
            }
        }
    }

    private static void validateButton(DialogDef.Button button, List<String> errors) {
        if (button.label() == null || button.label().isBlank()) {
            errors.add("every button needs a label");
        }
        if (button.width() != null && (button.width() < 1 || button.width() > 1024)) {
            errors.add("button '" + button.label() + "' width must be between 1 and 1024");
        }
        for (DialogDef.Action action : button.actions()) {
            if (action.type() == null || !ACTION_TYPES.contains(action.type())) {
                errors.add("button '" + button.label() + "' has unknown action type '" + action.type() + "'");
                continue;
            }
            if (!action.type().equals("close") && (action.value() == null || action.value().isBlank())) {
                errors.add("button '" + button.label() + "' action '" + action.type() + "' needs a value");
            }
            if (action.type().equals("open_url") && action.value() != null
                    && !action.value().startsWith("http://") && !action.value().startsWith("https://")) {
                errors.add("button '" + button.label() + "' open_url value must start with http:// or https://");
            }
        }
    }
}
