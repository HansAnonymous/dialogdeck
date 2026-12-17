package me.lmnts.dialogdeck.model;

import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Substitutes {player}, {uuid}, and {input:key} in action values.
 * Player typed input values have newlines stripped so a text field can never
 * smuggle a second command into a command action.
 */
public final class Placeholders {
    private static final Pattern INPUT = Pattern.compile("\\{input:([A-Za-z0-9_]+)}");

    private Placeholders() {
    }

    public static String substitute(String template, String playerName, UUID uuid,
                                    Map<String, String> inputValues) {
        if (template == null) {
            return "";
        }
        String result = template
                .replace("{player}", playerName == null ? "" : playerName)
                .replace("{uuid}", uuid == null ? "" : uuid.toString());
        Matcher matcher = INPUT.matcher(result);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String value = inputValues == null ? "" : inputValues.getOrDefault(matcher.group(1), "");
            matcher.appendReplacement(out, Matcher.quoteReplacement(sanitize(value)));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    static String sanitize(String value) {
        if (value == null) {
            return "";
        }
        return value.replaceAll("[\\r\\n]+", " ").trim();
    }
}
