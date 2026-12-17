package me.lmnts.dialogdeck.render;

import me.lmnts.dialogdeck.model.DialogDef;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MenuRendererTest {

    private DialogDef.SlotItem item(List<DialogDef.Action> actions,
                                    List<DialogDef.Action> right,
                                    List<DialogDef.Action> shift) {
        return new DialogDef.SlotItem(13, "COMPASS", null, "Warps", List.of(), null, null,
                actions, right, shift);
    }

    @Test
    void clickTypesPickTheirOwnActionsWithFallback() {
        DialogDef.Action left = new DialogDef.Action("open", "warps");
        DialogDef.Action right = new DialogDef.Action("player_command", "spawn");
        DialogDef.Action shift = new DialogDef.Action("message", "hi");
        DialogDef.SlotItem full = item(List.of(left), List.of(right), List.of(shift));
        assertEquals(List.of(left), MenuRenderer.actionsFor(full, false, false));
        assertEquals(List.of(right), MenuRenderer.actionsFor(full, false, true));
        assertEquals(List.of(shift), MenuRenderer.actionsFor(full, true, false));
        assertEquals(List.of(shift), MenuRenderer.actionsFor(full, true, true));

        DialogDef.SlotItem plain = item(List.of(left), List.of(), List.of());
        assertEquals(List.of(left), MenuRenderer.actionsFor(plain, false, true));
        assertEquals(List.of(left), MenuRenderer.actionsFor(plain, true, false));
    }
}
