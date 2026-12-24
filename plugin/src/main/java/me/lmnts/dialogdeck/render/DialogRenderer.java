package me.lmnts.dialogdeck.render;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.input.SingleOptionDialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import me.lmnts.dialogdeck.model.DialogDef;
import me.lmnts.dialogdeck.pack.PackGlyphs;
import me.lmnts.dialogdeck.pack.PackService;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * Turns a DialogDef into a native Paper dialog and runs button actions.
 */
public final class DialogRenderer {
    private final ActionRunner actions;
    private final PackService pack;

    public DialogRenderer(Plugin plugin, BiConsumer<Player, String> open, PackService pack) {
        this.actions = new ActionRunner(plugin, open);
        this.pack = pack;
    }

    public void show(Player player, DialogDef def) {
        player.showDialog(build(def, player));
    }

    Dialog build(DialogDef def, Player player) {
        DialogBase.Builder base = DialogBase.builder(text(def.title(), player))
                .canCloseWithEscape(def.canCloseWithEscapeOrDefault())
                .afterAction(afterAction(def.afterActionOrDefault()))
                .body(body(def, player))
                .inputs(inputs(def, player));
        if (def.externalTitle() != null && !def.externalTitle().isBlank()) {
            base.externalTitle(text(def.externalTitle(), player));
        }
        DialogType type = switch (def.type()) {
            case "notice" -> def.buttons().isEmpty()
                    ? DialogType.notice()
                    : DialogType.notice(button(def, def.buttons().get(0), player));
            case "drawn" -> drawnType(def, player);
            case "confirmation" -> DialogType.confirmation(
                    button(def, def.buttons().get(0), player),
                    button(def, def.buttons().get(1), player));
            default -> {
                var builder = DialogType.multiAction(
                        def.buttons().stream().map(b -> button(def, b, player)).toList());
                builder.columns(def.columnsOrDefault());
                if (def.exitButton() != null) {
                    builder.exitAction(button(def, def.exitButton(), player));
                }
                yield builder.build();
            }
        };
        return Dialog.create(factory -> factory.empty().base(base.build()).type(type));
    }

    private DialogBase.DialogAfterAction afterAction(String value) {
        return switch (value) {
            case "none" -> DialogBase.DialogAfterAction.NONE;
            case "wait_for_response" -> DialogBase.DialogAfterAction.WAIT_FOR_RESPONSE;
            default -> DialogBase.DialogAfterAction.CLOSE;
        };
    }

    private List<DialogBody> body(DialogDef def, Player player) {
        if (def.isDrawn()) {
            return drawnBody(def, player);
        }
        List<DialogBody> body = new ArrayList<>();
        for (DialogDef.Body element : def.body()) {
            if (element.type().equals("item")) {
                Material material = Material.matchMaterial(element.material());
                if (material != null) {
                    body.add(DialogBody.item(ItemStack.of(material, element.amountOrDefault())).build());
                }
            } else {
                body.add(DialogBody.plainMessage(text(element.text(), player), element.widthOrDefault()));
            }
        }
        return body;
    }

    /** Drawn dialogs: 0 or 1 button is a notice, more is a button grid. */
    private DialogType drawnType(DialogDef def, Player player) {
        if (def.buttons().size() <= 1 && def.exitButton() == null) {
            return def.buttons().isEmpty()
                    ? DialogType.notice()
                    : DialogType.notice(button(def, def.buttons().get(0), player));
        }
        var builder = DialogType.multiAction(
                def.buttons().stream().map(b -> button(def, b, player)).toList());
        builder.columns(def.columnsOrDefault());
        if (def.exitButton() != null) {
            builder.exitAction(button(def, def.exitButton(), player));
        }
        return builder.build();
    }

    /**
     * The picture: background and image elements composed into one plain
     * message line. The baseline sits at the canvas bottom; each glyph's
     * ascent (canvasHeight - y) lifts its top to y, and negative space
     * shifts place it at x, painting in element order so later elements
     * draw over earlier ones. Text elements follow as their own body
     * entries under the picture, shifted to x. Without a configured pack
     * the picture is skipped entirely and only title, text and buttons
     * show, so a drawn dialog never renders as placeholder boxes.
     */
    private List<DialogBody> drawnBody(DialogDef def, Player player) {
        List<DialogBody> body = new ArrayList<>();
        DialogDef.Canvas canvas = def.canvas();
        int canvasWidth = canvas == null ? 256 : canvas.widthOrDefault();
        int canvasHeight = canvas == null ? 144 : canvas.heightOrDefault();
        boolean picture = pack != null && pack.packConfigured() && canvas != null;
        if (picture) {
            Component line = pictureLine(def, canvasWidth, canvasHeight);
            if (line != null) {
                body.add(DialogBody.plainMessage(line, canvasWidth));
            }
        }
        for (DialogDef.Element element : def.elements()) {
            if (element.isImage() || element.text() == null) {
                continue;
            }
            Component text = text(element.text(), player);
            if (picture && element.xOrDefault() > 0) {
                text = Component.empty()
                        .append(Component.text(PackGlyphs.shift(element.xOrDefault()))
                                .font(PackService.GUI_FONT).color(NamedTextColor.WHITE))
                        .append(text);
            }
            int width = element.width() != null ? element.width() : canvasWidth;
            body.add(DialogBody.plainMessage(text, Math.max(1, Math.min(1024, width))));
        }
        return body;
    }

    /** One composed line of glyphs, or null when nothing can be drawn. */
    private Component pictureLine(DialogDef def, int canvasWidth, int canvasHeight) {
        record Piece(String asset, int x, int y, int width, int height) {
        }
        List<Piece> pieces = new ArrayList<>();
        String background = def.canvas().background();
        if (background != null && !background.isBlank()) {
            pieces.add(new Piece(background, 0, 0, canvasWidth, canvasHeight));
        }
        for (DialogDef.Element element : def.elements()) {
            if (element.isImage() && element.asset() != null
                    && element.width() != null && element.height() != null) {
                pieces.add(new Piece(element.asset(), element.xOrDefault(),
                        element.yOrDefault(), element.width(), element.height()));
            }
        }
        Component line = Component.empty();
        int cursor = 0;
        boolean drew = false;
        for (Piece piece : pieces) {
            int ascent = canvasHeight - piece.y();
            PackGlyphs.Glyph glyph = pack.glyph(piece.asset(), piece.width(),
                    piece.height(), ascent);
            if (glyph == null) {
                pack.warnMissing(piece.asset(), "Drawn dialog '" + def.id() + "'");
                continue;
            }
            line = line.append(Component.text(PackGlyphs.shift(piece.x() - cursor))
                    .font(PackService.GUI_FONT).color(NamedTextColor.WHITE));
            line = line.append(Component.text(glyph.character())
                    .font(PackService.GUI_FONT).color(NamedTextColor.WHITE));
            cursor = piece.x() + glyph.advance();
            drew = true;
        }
        if (!drew) {
            return null;
        }
        // Park the cursor at the right edge so the body keeps canvas width.
        line = line.append(Component.text(PackGlyphs.shift(canvasWidth - cursor))
                .font(PackService.GUI_FONT).color(NamedTextColor.WHITE));
        return line;
    }

    private List<DialogInput> inputs(DialogDef def, Player player) {
        List<DialogInput> inputs = new ArrayList<>();
        for (DialogDef.Input input : def.inputs()) {
            inputs.add(switch (input.type()) {
                case "bool" -> DialogInput.bool(input.key(), text(input.label(), player))
                        .initial(input.initialBool() != null && input.initialBool())
                        .onTrue(input.onTrue() == null ? "true" : input.onTrue())
                        .onFalse(input.onFalse() == null ? "false" : input.onFalse())
                        .build();
                case "single_option" -> DialogInput.singleOption(input.key(), text(input.label(), player),
                                input.options().stream()
                                        .map(o -> SingleOptionDialogInput.OptionEntry.create(
                                                o.id(), text(o.label() == null ? o.id() : o.label(), player),
                                                o.initialOrDefault()))
                                        .toList())
                        .width(input.widthOrDefault())
                        .labelVisible(input.labelVisibleOrDefault())
                        .build();
                case "number_range" -> {
                    var builder = DialogInput.numberRange(input.key(), text(input.label(), player),
                            input.min().floatValue(), input.max().floatValue());
                    builder.width(input.widthOrDefault());
                    if (input.initialNumber() != null) {
                        builder.initial(input.initialNumber().floatValue());
                    }
                    if (input.step() != null) {
                        builder.step(input.step().floatValue());
                    }
                    if (input.labelFormat() != null) {
                        builder.labelFormat(input.labelFormat());
                    }
                    yield builder.build();
                }
                default -> {
                    var builder = DialogInput.text(input.key(), text(input.label(), player));
                    builder.width(input.widthOrDefault());
                    builder.labelVisible(input.labelVisibleOrDefault());
                    if (input.initial() != null) {
                        builder.initial(input.initial());
                    }
                    if (input.maxLength() != null) {
                        builder.maxLength(input.maxLength());
                    }
                    yield builder.build();
                }
            });
        }
        return inputs;
    }

    private ActionButton button(DialogDef def, DialogDef.Button button, Player player) {
        ActionButton.Builder builder = ActionButton.builder(text(button.label(), player))
                .width(button.widthOrDefault());
        if (button.tooltip() != null && !button.tooltip().isBlank()) {
            builder.tooltip(text(button.tooltip(), player));
        }
        builder.action(action(def, button));
        return builder.build();
    }

    private DialogAction action(DialogDef def, DialogDef.Button button) {
        // A lone client side action can run without a server round trip, which
        // is what lets a link open while the dialog stays on screen.
        if (button.actions().size() == 1) {
            DialogDef.Action only = button.actions().get(0);
            String value = only.value() == null ? "" : only.value();
            if (!value.contains("{")) {
                ClickEvent event = switch (only.type()) {
                    case "open_url" -> ClickEvent.openUrl(value);
                    case "suggest_command" -> ClickEvent.suggestCommand(ActionRunner.withSlash(value));
                    case "copy_to_clipboard" -> ClickEvent.copyToClipboard(value);
                    default -> null;
                };
                if (event != null) {
                    return DialogAction.staticAction(event);
                }
            }
        }
        return DialogAction.customClick(
                (view, audience) -> {
                    if (audience instanceof Player player) {
                        runActions(def, button, player, view);
                    }
                },
                ClickCallback.Options.builder()
                        .uses(100)
                        .lifetime(Duration.ofHours(2))
                        .build());
    }

    private void runActions(DialogDef def, DialogDef.Button button, Player player,
                            DialogResponseView view) {
        actions.run(player, button.actions(), inputValues(def, view),
                player::closeDialog,
                "Dialog '" + def.id() + "' button '" + button.label() + "'");
    }

    private Map<String, String> inputValues(DialogDef def, DialogResponseView view) {
        Map<String, String> values = new HashMap<>();
        if (view == null) {
            return values;
        }
        for (DialogDef.Input input : def.inputs()) {
            String value = switch (input.type()) {
                case "bool" -> {
                    Boolean bool = view.getBoolean(input.key());
                    if (bool == null) {
                        yield "";
                    }
                    yield bool
                            ? (input.onTrue() == null ? "true" : input.onTrue())
                            : (input.onFalse() == null ? "false" : input.onFalse());
                }
                case "number_range" -> {
                    Float number = view.getFloat(input.key());
                    if (number == null) {
                        yield "";
                    }
                    yield number == Math.floor(number)
                            ? String.valueOf(number.intValue())
                            : String.valueOf(number);
                }
                default -> {
                    String text = view.getText(input.key());
                    yield text == null ? "" : text;
                }
            };
            values.put(input.key(), value);
        }
        return values;
    }

    private Component text(String miniMessage, Player player) {
        return ActionRunner.text(miniMessage, player);
    }
}
