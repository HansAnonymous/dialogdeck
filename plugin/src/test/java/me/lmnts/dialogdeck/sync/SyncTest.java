package me.lmnts.dialogdeck.sync;

import me.lmnts.dialogdeck.model.DialogDef;
import org.junit.jupiter.api.Test;

import java.security.GeneralSecurityException;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SyncTest {

    // Vector produced by Node WebCrypto (same API the editor uses), key and
    // iv are 0..31 and 0..11. If this passes, Java and the browser agree on
    // the wire format in both directions.
    private static final String VECTOR_KEY = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8";
    private static final String VECTOR_CIPHERTEXT =
            "AAECAwQFBgcICQoLPCCgfreWq3TjY626ncscBOK66FODWWUnZRqJOv9BLzM8_Fg9ZuYXMEg6";
    private static final String VECTOR_PLAINTEXT = "{\"version\":1,\"dialogs\":[]}";

    @Test
    void decryptsBrowserCiphertext() throws Exception {
        assertEquals(VECTOR_PLAINTEXT, SyncCrypto.decrypt(VECTOR_KEY, VECTOR_CIPHERTEXT));
    }

    @Test
    void encryptsToBrowserCiphertext() throws Exception {
        byte[] iv = Base64.getUrlDecoder().decode("AAECAwQFBgcICQoL");
        assertEquals(VECTOR_CIPHERTEXT,
                SyncCrypto.encryptWithIv(VECTOR_KEY, iv, VECTOR_PLAINTEXT));
    }

    @Test
    void roundtripAndWrongKeyFails() throws Exception {
        String key = SyncCrypto.randomToken(32);
        String ciphertext = SyncCrypto.encrypt(key, "hello dialogs");
        assertEquals("hello dialogs", SyncCrypto.decrypt(key, ciphertext));
        assertThrows(GeneralSecurityException.class,
                () -> SyncCrypto.decrypt(SyncCrypto.randomToken(32), ciphertext));
    }

    private DialogDef def(String id, String title, DialogDef.Action... actions) {
        return new DialogDef(id, title, null, "multi_action", null, null, null, null,
                List.of(), List.of(),
                List.of(new DialogDef.Button("Go", null, null, List.of(actions))), null, null, null, List.of(), null, null, List.of());
    }

    @Test
    void diffCallsOutNewConsoleCommands() {
        Map<String, DialogDef> current = Map.of(
                "welcome", def("welcome", "Hi"),
                "old", def("old", "Old"));
        List<DialogDef> incoming = List.of(
                def("welcome", "Hi there",
                        new DialogDef.Action("console_command", "give {player} diamond")),
                def("warps", "Warps"));
        DialogDiff.Result diff = DialogDiff.between(current, incoming);
        assertEquals(List.of("warps"), diff.added());
        assertEquals(List.of("old"), diff.removed());
        assertEquals(List.of("welcome"), diff.changed());
        assertEquals(List.of("welcome: give {player} diamond"), diff.newConsoleCommands());
        assertTrue(diff.summaryLines().stream()
                .anyMatch(line -> line.startsWith("New console command:")));
    }

    @Test
    void diffEmptyWhenUnchanged() {
        DialogDef welcome = def("welcome", "Hi");
        DialogDiff.Result diff = DialogDiff.between(Map.of("welcome", welcome), List.of(welcome));
        assertTrue(diff.isEmpty());
        assertEquals(List.of("No changes."), diff.summaryLines());
    }

    @Test
    void diffCallsOutConsoleCommandsInMenuItems() {
        DialogDef menu = new DialogDef("menu", "Menu", null, "inventory", null, null, null, null,
                List.of(), List.of(), List.of(), null, 3, null,
                List.of(new DialogDef.SlotItem(13, "DIAMOND", null, "Free", List.of(), null, null,
                        List.of(new DialogDef.Action("open", "welcome")),
                        List.of(new DialogDef.Action("console_command", "give {player} diamond")),
                        List.of())), null, null, List.of());
        DialogDiff.Result diff = DialogDiff.between(Map.of(), List.of(menu));
        assertEquals(List.of("menu"), diff.added());
        assertEquals(List.of("menu: give {player} diamond"), diff.newConsoleCommands());
    }

    @Test
    void diffCallsOutConsoleCommandsInDrawnButtons() {
        DialogDef drawn = new DialogDef("drawn", "Drawn", null, "drawn", 3, null, null, null,
                List.of(), List.of(),
                List.of(new DialogDef.Button("Free", null, null,
                        List.of(new DialogDef.Action("console_command", "give {player} diamond")))),
                null, null, null, List.of(), null,
                new DialogDef.Canvas(256, 144, "drawn_example"),
                List.of(new DialogDef.Element("text", null, 8, 8, null, null, "Hub")));
        DialogDiff.Result diff = DialogDiff.between(Map.of(), List.of(drawn));
        assertEquals(List.of("drawn"), diff.added());
        assertEquals(List.of("drawn: give {player} diamond"), diff.newConsoleCommands());
    }
}
