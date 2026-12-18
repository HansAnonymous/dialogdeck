package me.lmnts.dialogdeck.render;

import me.lmnts.dialogdeck.model.DialogDef;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * Renders inventory menus (chest GUIs) and guards them: every click and drag
 * while a menu is open is cancelled, so menu items can never be taken, moved,
 * or duplicated. Clicking a slot runs its actions instead.
 */
public final class MenuRenderer implements Listener {
    private final Plugin plugin;
    private final ActionRunner actions;
    private final java.util.function.BiFunction<Player, DialogDef, Component> title;

    public MenuRenderer(Plugin plugin, BiConsumer<Player, String> open,
                        java.util.function.BiFunction<Player, DialogDef, Component> title) {
        this.plugin = plugin;
        this.actions = new ActionRunner(plugin, open);
        this.title = title;
    }

    /** Marks an inventory as a DialogDeck menu and remembers its items. */
    static final class MenuHolder implements InventoryHolder {
        final String menuId;
        final UUID playerId;
        final Map<Integer, DialogDef.SlotItem> items = new HashMap<>();
        Inventory inventory;

        MenuHolder(String menuId, UUID playerId) {
            this.menuId = menuId;
            this.playerId = playerId;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    public void show(Player player, DialogDef def) {
        int size = def.rowsOrDefault() * 9;
        MenuHolder holder = new MenuHolder(def.id(), player.getUniqueId());
        Inventory inventory = Bukkit.createInventory(holder, size,
                title.apply(player, def));
        holder.inventory = inventory;

        if (def.filler() != null && !def.filler().isBlank()) {
            Material filler = Material.matchMaterial(def.filler());
            if (filler != null) {
                ItemStack fillerItem = plainItem(filler, 1);
                for (int i = 0; i < size; i++) {
                    inventory.setItem(i, fillerItem);
                }
            }
        }
        for (DialogDef.SlotItem item : def.slots()) {
            int slot = item.slotOrDefault();
            if (slot < 0 || slot >= size) {
                continue;
            }
            holder.items.put(slot, item);
            inventory.setItem(slot, buildItem(item, player));
        }
        player.openInventory(inventory);
    }

    private ItemStack buildItem(DialogDef.SlotItem item, Player player) {
        Material material = Material.matchMaterial(item.material());
        if (material == null) {
            material = Material.BARRIER;
        }
        ItemStack stack = ItemStack.of(material, item.amountOrDefault());
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            if (item.name() != null && !item.name().isBlank()) {
                meta.displayName(noItalic(ActionRunner.text(item.name(), player)));
            }
            if (!item.lore().isEmpty()) {
                meta.lore(item.lore().stream()
                        .map(line -> noItalic(ActionRunner.text(line, player)))
                        .toList());
            }
            if (item.customModelData() != null) {
                meta.setCustomModelData(item.customModelData());
            }
            // Menu items are buttons, not gear: hide attribute and enchant
            // tooltip clutter. Glow is a hidden enchant.
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS,
                    ItemFlag.HIDE_ADDITIONAL_TOOLTIP, ItemFlag.HIDE_UNBREAKABLE);
            stack.setItemMeta(meta);
        }
        if (item.glowOrDefault()) {
            stack.addUnsafeEnchantment(Enchantment.UNBREAKING, 1);
        }
        return stack;
    }

    private ItemStack plainItem(Material material, int amount) {
        ItemStack stack = ItemStack.of(material, amount);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            // Blank name so filler panes do not show a tooltip label.
            meta.displayName(Component.text(" "));
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    /** Renamed items render italic by default in vanilla; authors opt in. */
    private Component noItalic(Component component) {
        return component.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    /**
     * Which actions a click runs. Shift and right clicks use their own lists
     * when present and fall back to the plain list otherwise.
     */
    static List<DialogDef.Action> actionsFor(DialogDef.SlotItem item,
                                             boolean shiftClick, boolean rightClick) {
        if (shiftClick && !item.shiftActions().isEmpty()) {
            return item.shiftActions();
        }
        if (rightClick && !item.rightActions().isEmpty()) {
            return item.rightActions();
        }
        return item.actions();
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof MenuHolder holder)) {
            return;
        }
        // Cancel everything while a menu is open: top inventory clicks,
        // shift-clicks from the player inventory, number keys, double click
        // collect, all of it. Items in a menu are never movable.
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (!holder.playerId.equals(player.getUniqueId())) {
            return;
        }
        if (event.getClickedInventory() == null
                || !event.getClickedInventory().equals(event.getView().getTopInventory())) {
            return;
        }
        DialogDef.SlotItem item = holder.items.get(event.getSlot());
        if (item == null) {
            return; // filler or empty slot
        }
        List<DialogDef.Action> toRun = actionsFor(item, event.isShiftClick(), event.isRightClick());
        if (toRun.isEmpty()) {
            return;
        }
        // Run next tick: opening another menu or dialog from inside the click
        // event can fight with the inventory the client is still processing.
        String context = "Menu '" + holder.menuId + "' slot " + event.getSlot();
        Bukkit.getScheduler().runTask(plugin,
                () -> actions.run(player, toRun, Map.of(), player::closeInventory, context));
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof MenuHolder)) {
            return;
        }
        int topSize = event.getView().getTopInventory().getSize();
        if (event.getRawSlots().stream().anyMatch(slot -> slot < topSize)) {
            event.setCancelled(true);
        }
    }
}
