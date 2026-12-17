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
        Button exitButton
) {
    public DialogDef {
        type = type == null || type.isBlank() ? "multi_action" : type;
        body = body == null ? List.of() : List.copyOf(body);
        inputs = inputs == null ? List.of() : List.copyOf(inputs);
        buttons = buttons == null ? List.of() : List.copyOf(buttons);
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
}
