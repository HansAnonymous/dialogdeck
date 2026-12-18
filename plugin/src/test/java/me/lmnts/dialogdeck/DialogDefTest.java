package me.lmnts.dialogdeck;

import me.lmnts.dialogdeck.model.DialogDef;
import me.lmnts.dialogdeck.model.DialogValidator;
import me.lmnts.dialogdeck.model.Placeholders;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DialogDefTest {

    private DialogDef def(String type, List<DialogDef.Button> buttons) {
        return new DialogDef("test", "Title", null, type, null, null, null, null,
                List.of(), List.of(), buttons, null, null, null, List.of(), null);
    }

    private DialogDef.Button button(String label, DialogDef.Action... actions) {
        return new DialogDef.Button(label, null, null, List.of(actions));
    }

    @Test
    void validMultiActionPasses() {
        DialogDef def = def("multi_action",
                List.of(button("Go", new DialogDef.Action("player_command", "spawn"))));
        assertEquals(List.of(), DialogValidator.validate(def));
    }

    @Test
    void confirmationNeedsExactlyTwoButtons() {
        DialogDef def = def("confirmation", List.of(button("Only one")));
        assertTrue(DialogValidator.validate(def).stream()
                .anyMatch(e -> e.contains("exactly 2 buttons")));
    }

    @Test
    void unknownActionAndBadUrlAreRejected() {
        DialogDef def = def("multi_action", List.of(
                button("Bad", new DialogDef.Action("explode", "now")),
                button("Link", new DialogDef.Action("open_url", "ftp://example.com"))));
        List<String> errors = DialogValidator.validate(def);
        assertTrue(errors.stream().anyMatch(e -> e.contains("unknown action type")));
        assertTrue(errors.stream().anyMatch(e -> e.contains("open_url")));
    }

    @Test
    void duplicateInputKeysAndBadRangesAreRejected() {
        DialogDef.Input text = new DialogDef.Input("name", "text", "Name", null, null,
                null, null, null, null, null, null, List.of(), null, null, null, null);
        DialogDef.Input range = new DialogDef.Input("name", "number_range", "Volume", null, null,
                null, null, 500.0, null, null, null, List.of(), 0.0, 100.0, null, null);
        DialogDef def = new DialogDef("test", "Title", null, "multi_action", null, null, null, null,
                List.of(), List.of(text, range), List.of(button("Ok")), null, null, null, List.of(), null);
        List<String> errors = DialogValidator.validate(def);
        assertTrue(errors.stream().anyMatch(e -> e.contains("duplicate input key")));
        assertTrue(errors.stream().anyMatch(e -> e.contains("outside min..max")));
    }

    @Test
    void placeholdersSubstituteAndStripNewlines() {
        UUID uuid = UUID.randomUUID();
        String result = Placeholders.substitute(
                "kick {input:target} by {player} ({uuid})",
                "Hans", uuid, Map.of("target", "Steve\nop Steve"));
        assertEquals("kick Steve op Steve by Hans (" + uuid + ")", result);
        assertFalse(result.contains("\n"));
    }

    @Test
    void shippedExamplesAllLoad() {
        DialogStore store = new DialogStore();
        DialogStore.LoadResult result = store.load(Path.of("src/main/resources/dialogs"));
        assertEquals(List.of(), result.errors());
        assertEquals(5, result.loaded());
        assertTrue(store.get("menu").isMenu());
        assertEquals(3, store.get("menu").rowsOrDefault());
    }

    @Test
    void storeLoadsGoodFilesAndSkipsBadOnes(@TempDir Path folder) throws Exception {
        Files.writeString(folder.resolve("good.json"), """
                {"id":"good","title":"Hi","buttons":[
                  {"label":"Go","actions":[{"type":"close"}]}]}
                """);
        Files.writeString(folder.resolve("bad.json"), """
                {"id":"Bad ID!","title":"","buttons":[]}
                """);
        Files.writeString(folder.resolve("broken.json"), "{not json");
        DialogStore store = new DialogStore();
        DialogStore.LoadResult result = store.load(folder);
        assertEquals(1, result.loaded());
        assertEquals(4, result.errors().size());
        assertEquals("Hi", store.get("good").title());
    }

    private DialogDef menu(Integer rows, String filler, List<DialogDef.SlotItem> slots) {
        return new DialogDef("menu", "Menu", null, "inventory", null, null, null, null,
                List.of(), List.of(), List.of(), null, rows, filler, slots, null);
    }

    private DialogDef.SlotItem slot(int slot, String material, DialogDef.Action... actions) {
        return new DialogDef.SlotItem(slot, material, null, "Item", List.of(), null, null,
                List.of(actions), List.of(), List.of());
    }

    @Test
    void validMenuPasses() {
        DialogDef def = menu(3, "GRAY_STAINED_GLASS_PANE", List.of(
                slot(13, "COMPASS", new DialogDef.Action("open", "warps")),
                slot(22, "BARRIER", new DialogDef.Action("close", null))));
        assertEquals(List.of(), DialogValidator.validate(def));
        assertTrue(def.isMenu());
    }

    @Test
    void openAliasesAreValidActions() {
        DialogDef def = def("multi_action", List.of(
                button("A", new DialogDef.Action("open", "menu")),
                button("B", new DialogDef.Action("open_dialog", "welcome")),
                button("C", new DialogDef.Action("open_menu", "menu"))));
        assertEquals(List.of(), DialogValidator.validate(def));
    }

    @Test
    void badMenuRowsSlotsAndMaterialsAreRejected() {
        DialogDef def = menu(7, "NOT_A_MATERIAL", List.of(
                slot(0, "COMPASS"),
                slot(0, "BOOK"),
                slot(99, "ALSO_NOT_A_MATERIAL"),
                new DialogDef.SlotItem(5, "DIAMOND", 65, "Too many", List.of(), null, null,
                        List.of(), List.of(), List.of())));
        List<String> errors = DialogValidator.validate(def);
        assertTrue(errors.stream().anyMatch(e -> e.contains("rows must be between 1 and 6")), errors.toString());
        assertTrue(errors.stream().anyMatch(e -> e.contains("filler has unknown material")), errors.toString());
        assertTrue(errors.stream().anyMatch(e -> e.contains("duplicate slot 0")), errors.toString());
        assertTrue(errors.stream().anyMatch(e -> e.contains("slot 99 is outside")), errors.toString());
        assertTrue(errors.stream().anyMatch(e -> e.contains("unknown material 'ALSO_NOT_A_MATERIAL'")), errors.toString());
        assertTrue(errors.stream().anyMatch(e -> e.contains("amount must be between 1 and 64")), errors.toString());
    }

    @Test
    void backgroundValidation() {
        DialogDef good = new DialogDef("menu", "Menu", null, "inventory", null, null, null, null,
                List.of(), List.of(), List.of(), null, 3, null, List.of(),
                new DialogDef.Background("example_hub", -8, 0, 168, null));
        assertEquals(List.of(), DialogValidator.validate(good));

        DialogDef bad = new DialogDef("menu", "Menu", null, "inventory", null, null, null, null,
                List.of(), List.of(), List.of(), null, 3, null, List.of(),
                new DialogDef.Background("../secret", -999, 999, 4, null));
        List<String> errors = DialogValidator.validate(bad);
        assertTrue(errors.stream().anyMatch(e -> e.contains("background asset")), errors.toString());
        assertTrue(errors.stream().anyMatch(e -> e.contains("offsetX")), errors.toString());
        assertTrue(errors.stream().anyMatch(e -> e.contains("offsetY")), errors.toString());

        DialogDef shortHeight = new DialogDef("menu", "Menu", null, "inventory", null, null, null,
                null, List.of(), List.of(), List.of(), null, 3, null, List.of(),
                new DialogDef.Background("hub", null, 0, 4, null));
        assertTrue(DialogValidator.validate(shortHeight).stream()
                .anyMatch(e -> e.contains("less than its ascent")));

        DialogDef onDialog = new DialogDef("welcome", "Hi", null, "notice", null, null, null,
                null, List.of(), List.of(), List.of(button("Ok")), null, null, null, List.of(),
                new DialogDef.Background("hub", null, null, null, null));
        assertTrue(DialogValidator.validate(onDialog).stream()
                .anyMatch(e -> e.contains("background only applies")));
    }

    @Test
    void slotOutsideSmallMenuIsRejected() {
        DialogDef def = menu(1, null, List.of(slot(9, "COMPASS")));
        assertTrue(DialogValidator.validate(def).stream()
                .anyMatch(e -> e.contains("slot 9 is outside a 1 row menu")));
    }
}
