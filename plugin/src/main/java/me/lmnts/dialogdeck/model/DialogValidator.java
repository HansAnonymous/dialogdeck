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
    /** Asset names become file names, so no slashes or dots, ever. */
    public static final Pattern ASSET_NAME = Pattern.compile("[a-z0-9][a-z0-9_-]*");
    private static final Set<String> TYPES = Set.of("notice", "confirmation", "multi_action", "inventory", "drawn");
    private static final Set<String> AFTER_ACTIONS = Set.of("close", "none", "wait_for_response");
    private static final Set<String> BODY_TYPES = Set.of("text", "item");
    private static final Set<String> INPUT_TYPES = Set.of("text", "bool", "single_option", "number_range");
    private static final Set<String> ACTION_TYPES = Set.of(
            "open", "open_dialog", "open_menu", "player_command", "console_command", "message",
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
            case "inventory" -> {
                // Menus are validated below; buttons and inputs do not apply.
            }
            case "drawn" -> {
                // Any button count works: 0 or 1 renders as a notice, more
                // as a multi_action grid under the picture.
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
        validateMenu(def, errors);
        validateDrawn(def, errors);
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
        validateActions("button '" + button.label() + "'", button.actions(), errors);
    }

    private static void validateActions(String owner, List<DialogDef.Action> actions,
                                        List<String> errors) {
        for (DialogDef.Action action : actions) {
            if (action.type() == null || !ACTION_TYPES.contains(action.type())) {
                errors.add(owner + " has unknown action type '" + action.type() + "'");
                continue;
            }
            if (!action.type().equals("close") && (action.value() == null || action.value().isBlank())) {
                errors.add(owner + " action '" + action.type() + "' needs a value");
            }
            if (action.type().equals("open_url") && action.value() != null
                    && !action.value().startsWith("http://") && !action.value().startsWith("https://")) {
                errors.add(owner + " open_url value must start with http:// or https://");
            }
        }
    }

    private static void validateMenu(DialogDef def, List<String> errors) {
        if (def.rows() != null && (def.rows() < 1 || def.rows() > 6)) {
            errors.add("rows must be between 1 and 6");
        }
        if (def.filler() != null && !def.filler().isBlank()
                && Material.matchMaterial(def.filler()) == null) {
            errors.add("filler has unknown material '" + def.filler() + "'");
        }
        int size = def.rowsOrDefault() * 9;
        Set<Integer> seenSlots = new HashSet<>();
        for (DialogDef.SlotItem item : def.slots()) {
            int slot = item.slotOrDefault();
            if (slot < 0 || slot >= size) {
                errors.add("slot " + slot + " is outside a " + def.rowsOrDefault()
                        + " row menu (0 to " + (size - 1) + ")");
            } else if (!seenSlots.add(slot)) {
                errors.add("duplicate slot " + slot);
            }
            if (item.material() == null || Material.matchMaterial(item.material()) == null) {
                errors.add("slot " + slot + " has unknown material '" + item.material() + "'");
            }
            if (item.amount() != null && (item.amount() < 1 || item.amount() > 64)) {
                errors.add("slot " + slot + " amount must be between 1 and 64");
            }
            validateActions("slot " + slot, item.actions(), errors);
            validateActions("slot " + slot + " right click", item.rightActions(), errors);
            validateActions("slot " + slot + " shift click", item.shiftActions(), errors);
        }
        validateBackground(def, errors);
    }

    private static void validateBackground(DialogDef def, List<String> errors) {
        DialogDef.Background background = def.background();
        if (background == null) {
            return;
        }
        if (!def.isMenu()) {
            errors.add("background only applies to inventory menus");
        }
        if (background.asset() == null || !ASSET_NAME.matcher(background.asset()).matches()) {
            errors.add("background asset must be lowercase letters, digits, - or _, "
                    + "starting with a letter or digit, got '" + background.asset() + "'");
        }
        if (background.offsetX() != null
                && (background.offsetX() < -256 || background.offsetX() > 256)) {
            errors.add("background offsetX must be between -256 and 256");
        }
        if (background.offsetY() != null
                && (background.offsetY() < -128 || background.offsetY() > 256)) {
            errors.add("background offsetY must be between -128 and 256");
        }
        if (background.height() != null) {
            if (background.height() < 1 || background.height() > 512) {
                errors.add("background height must be between 1 and 512");
            } else if (background.height() < background.ascent()) {
                // The client rejects a bitmap provider whose ascent is
                // greater than its height.
                errors.add("background height " + background.height()
                        + " is less than its ascent " + background.ascent()
                        + "; raise height or offsetY");
            }
        }
    }

    private static void validateDrawn(DialogDef def, List<String> errors) {
        if (!def.isDrawn()) {
            if (def.canvas() != null) {
                errors.add("canvas only applies to drawn dialogs");
            }
            if (!def.elements().isEmpty()) {
                errors.add("elements only apply to drawn dialogs");
            }
            return;
        }
        if (!def.body().isEmpty()) {
            errors.add("drawn dialogs use elements, not body");
        }
        if (!def.inputs().isEmpty()) {
            errors.add("drawn dialogs do not support inputs yet");
        }
        DialogDef.Canvas canvas = def.canvas();
        if (canvas == null) {
            errors.add("drawn dialogs need a canvas with width and height");
            return;
        }
        int width = canvas.widthOrDefault();
        int height = canvas.heightOrDefault();
        if (width < 64 || width > 512) {
            errors.add("canvas width must be between 64 and 512");
        }
        if (height < 32 || height > 512) {
            errors.add("canvas height must be between 32 and 512");
        }
        if (canvas.background() != null && !canvas.background().isBlank()
                && !ASSET_NAME.matcher(canvas.background()).matches()) {
            errors.add("canvas background asset must be lowercase letters, digits, - or _, "
                    + "got '" + canvas.background() + "'");
        }
        if (def.elements().size() > 64) {
            errors.add("drawn dialogs allow at most 64 elements, got " + def.elements().size());
        }
        for (int i = 0; i < def.elements().size(); i++) {
            DialogDef.Element element = def.elements().get(i);
            String owner = "element " + (i + 1);
            if (element.type() == null
                    || !(element.type().equals("image") || element.type().equals("text"))) {
                errors.add(owner + " type must be image or text, got '" + element.type() + "'");
                continue;
            }
            int x = element.xOrDefault();
            int y = element.yOrDefault();
            if (x < 0 || x >= width) {
                errors.add(owner + " x must be between 0 and " + (width - 1));
            }
            if (y < 0 || y >= height) {
                errors.add(owner + " y must be between 0 and " + (height - 1));
            }
            if (element.isImage()) {
                if (element.asset() == null || !ASSET_NAME.matcher(element.asset()).matches()) {
                    errors.add(owner + " asset must be lowercase letters, digits, - or _, "
                            + "got '" + element.asset() + "'");
                }
                if (element.width() == null || element.width() < 1 || element.width() > 512) {
                    errors.add(owner + " width must be between 1 and 512");
                } else if (x + element.width() > width) {
                    errors.add(owner + " extends past the right edge of the canvas");
                }
                if (element.height() == null || element.height() < 1 || element.height() > 512) {
                    errors.add(owner + " height must be between 1 and 512");
                } else if (y + element.height() > height) {
                    errors.add(owner + " extends past the bottom edge of the canvas");
                }
            } else {
                if (element.text() == null || element.text().isBlank()) {
                    errors.add(owner + " text element needs text");
                }
                if (element.width() != null
                        && (element.width() < 1 || element.width() > 1024)) {
                    errors.add(owner + " width must be between 1 and 1024");
                }
            }
        }
    }
}
