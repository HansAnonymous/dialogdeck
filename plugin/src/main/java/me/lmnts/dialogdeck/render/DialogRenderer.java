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
import me.lmnts.dialogdeck.model.Placeholders;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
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
import java.util.logging.Level;

/**
 * Turns a DialogDef into a native Paper dialog and runs button actions.
 */
public final class DialogRenderer {
    private static final MiniMessage MINI = MiniMessage.miniMessage();

    private final Plugin plugin;
    private final BiConsumer<Player, String> openDialog;

    public DialogRenderer(Plugin plugin, BiConsumer<Player, String> openDialog) {
        this.plugin = plugin;
        this.openDialog = openDialog;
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
                    case "suggest_command" -> ClickEvent.suggestCommand(withSlash(value));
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
        Map<String, String> values = inputValues(def, view);
        for (DialogDef.Action action : button.actions()) {
            String value = Placeholders.substitute(action.value(), player.getName(),
                    player.getUniqueId(), values);
            try {
                runAction(action.type(), value, player);
            } catch (RuntimeException e) {
                plugin.getLogger().log(Level.WARNING,
                        "Dialog '" + def.id() + "' button '" + button.label()
                                + "' action '" + action.type() + "' failed", e);
            }
        }
    }

    private void runAction(String type, String value, Player player) {
        switch (type) {
            case "open_dialog" -> openDialog.accept(player, value.trim());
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
            case "close" -> player.closeDialog();
            default -> plugin.getLogger().warning("Unknown dialog action type: " + type);
        }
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

    private Component text(String miniMessage) {
        return MINI.deserialize(miniMessage == null ? "" : miniMessage);
    }

    private Component text(String miniMessage, Player player) {
        String substituted = Placeholders.substitute(miniMessage, player.getName(),
                player.getUniqueId(), Map.of());
        return MINI.deserialize(substituted);
    }

    private String stripSlash(String command) {
        String trimmed = command.trim();
        return trimmed.startsWith("/") ? trimmed.substring(1) : trimmed;
    }

    private String withSlash(String command) {
        String trimmed = command.trim();
        return trimmed.startsWith("/") ? trimmed : "/" + trimmed;
    }
}
