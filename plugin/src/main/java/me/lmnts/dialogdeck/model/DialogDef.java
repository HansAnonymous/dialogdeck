package me.lmnts.dialogdeck.model;

import java.util.List;

/**
 * One dialog definition, as stored in a JSON file and edited by the web editor.
 * Text fields use MiniMessage formatting. See docs/SCHEMA.md.
 */
public record DialogDef(
        String id,
        String title,
        String externalTitle,
        String type,
        Integer columns,
        Boolean canCloseWithEscape,
        String afterAction,
        String permission,
        List<Body> body,
        List<Input> inputs,
        List<Button> buttons,
        Button exitButton,
        Integer rows,
        String filler,
        List<SlotItem> slots,
        Background background,
        Canvas canvas,
        List<Element> elements
) {
    public DialogDef {
        type = type == null || type.isBlank() ? "multi_action" : type;
        body = body == null ? List.of() : List.copyOf(body);
        inputs = inputs == null ? List.of() : List.copyOf(inputs);
        buttons = buttons == null ? List.of() : List.copyOf(buttons);
        slots = slots == null ? List.of() : List.copyOf(slots);
        elements = elements == null ? List.of() : List.copyOf(elements);
    }

    /** True for chest inventory menus, false for native dialogs. */
    public boolean isMenu() {
        return "inventory".equals(type);
    }

    /** True for drawn dialogs: a picture canvas on a native dialog. */
    public boolean isDrawn() {
        return "drawn".equals(type);
    }

    public int rowsOrDefault() {
        return rows == null ? 3 : rows;
    }

    public int columnsOrDefault() {
        return columns == null ? 2 : columns;
    }

    public boolean canCloseWithEscapeOrDefault() {
        return canCloseWithEscape == null || canCloseWithEscape;
    }

    public String afterActionOrDefault() {
        return afterAction == null || afterAction.isBlank() ? "close" : afterAction;
    }

    public record Body(String type, String text, Integer width, String material, Integer amount) {
        public int widthOrDefault() {
            return width == null ? 200 : width;
        }

        public int amountOrDefault() {
            return amount == null ? 1 : amount;
        }
    }

    public record Input(
            String key,
            String type,
            String label,
            Integer width,
            Boolean labelVisible,
            String initial,
            Boolean initialBool,
            Double initialNumber,
            Integer maxLength,
            String onTrue,
            String onFalse,
            List<Option> options,
            Double min,
            Double max,
            Double step,
            String labelFormat
    ) {
        public Input {
            options = options == null ? List.of() : List.copyOf(options);
        }

        public int widthOrDefault() {
            return width == null ? 200 : width;
        }

        public boolean labelVisibleOrDefault() {
            return labelVisible == null || labelVisible;
        }
    }

    public record Option(String id, String label, Boolean initial) {
        public boolean initialOrDefault() {
            return initial != null && initial;
        }
    }

    public record Button(String label, String tooltip, Integer width, List<Action> actions) {
        public Button {
            actions = actions == null ? List.of() : List.copyOf(actions);
        }

        public int widthOrDefault() {
            return width == null ? 150 : width;
        }
    }

    public record Action(String type, String value) {
    }

    /**
     * One clickable item in an inventory menu. Slot is 0-based, left to right,
     * top to bottom, so slot 13 is the center of a 3 row menu. Right and shift
     * click actions fall back to the plain actions when absent.
     */
    public record SlotItem(
            Integer slot,
            String material,
            Integer amount,
            String name,
            List<String> lore,
            Boolean glow,
            Integer customModelData,
            List<Action> actions,
            List<Action> rightActions,
            List<Action> shiftActions
    ) {
        public SlotItem {
            lore = lore == null ? List.of() : List.copyOf(lore);
            actions = actions == null ? List.of() : List.copyOf(actions);
            rightActions = rightActions == null ? List.of() : List.copyOf(rightActions);
            shiftActions = shiftActions == null ? List.of() : List.copyOf(shiftActions);
        }

        public int slotOrDefault() {
            return slot == null ? -1 : slot;
        }

        public int amountOrDefault() {
            return amount == null ? 1 : amount;
        }

        public boolean glowOrDefault() {
            return glow != null && glow;
        }
    }

    /**
     * Drawn menu background from the generated resource pack. The asset is a
     * PNG in plugins/DialogDeck/assets/&lt;asset&gt;.png, drawn as a font glyph
     * in the inventory title. Defaults place a full chest sized image
     * (176 wide, 114 + 18 * rows tall) exactly over the chest: the title
     * starts 8px from the left edge, so offsetX -8 moves the glyph onto the
     * left edge, and ascent 13 puts its top on the top edge. offsetY moves
     * the image down (positive) or up. height is the drawn height in GUI
     * pixels; absent means the PNG's own height. showTitle false hides the
     * text title for art that already carries its own.
     */
    public record Background(
            String asset,
            Integer offsetX,
            Integer offsetY,
            Integer height,
            Boolean showTitle
    ) {
        public int offsetXOrDefault() {
            return offsetX == null ? -8 : offsetX;
        }

        public int offsetYOrDefault() {
            return offsetY == null ? 0 : offsetY;
        }

        public boolean showTitleOrDefault() {
            return showTitle == null || showTitle;
        }

        /** Bitmap provider ascent: 13 aligns the top with the chest top. */
        public int ascent() {
            return 13 - offsetYOrDefault();
        }
    }

    /**
     * Drawn dialog canvas in GUI pixels. The picture is composed into one
     * plain message body entry from font glyphs; buttons stay native dialog
     * buttons in a grid under it. background is an optional asset name drawn
     * stretched over the whole canvas.
     */
    public record Canvas(Integer width, Integer height, String background) {
        public int widthOrDefault() {
            return width == null ? 256 : width;
        }

        public int heightOrDefault() {
            return height == null ? 144 : height;
        }
    }

    /**
     * One drawn element. Image elements reference a PNG asset and are drawn
     * at x, y with the given drawn size. Text elements carry MiniMessage;
     * in game they render under the picture, shifted to x, because native
     * dialog text cannot float at an arbitrary y inside the picture.
     */
    public record Element(
            String type,
            String asset,
            Integer x,
            Integer y,
            Integer width,
            Integer height,
            String text
    ) {
        public int xOrDefault() {
            return x == null ? 0 : x;
        }

        public int yOrDefault() {
            return y == null ? 0 : y;
        }

        public boolean isImage() {
            return "image".equals(type);
        }
    }
}
