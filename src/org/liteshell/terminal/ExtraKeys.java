package org.liteshell.terminal;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Reads the Termux extra-keys layout from ~/.termux/termux.properties. */
final class ExtraKeys {
    static final String DEFAULT_VALUE = "[['ESC','/','PGUP','TAB','ALT','KEYBOARD','UP','HOME','END'],"
            + "['CTRL','ENTER','PGDN','INS','DEL','LEFT','DOWN','RIGHT','BACKSPACE']]";

    private static final String[][] DEFAULT = {
            {"ESC", "/", "PGUP", "TAB", "ALT", "KEYBOARD", "UP", "HOME", "END"},
            {"CTRL", "ENTER", "PGDN", "INS", "DEL", "LEFT", "DOWN", "RIGHT", "BACKSPACE"}
    };

    static String defaultValue() {
        return DEFAULT_VALUE;
    }

    static String[][] defaultLayout() {
        return copyDefault();
    }

    /** Key names that are sent as Android key events instead of literal text. */
    private static final Set<String> NAMED = new HashSet<>(Arrays.asList(
            "ESC", "TAB", "HOME", "END", "PGUP", "PGDN", "INS", "DEL", "BACKSPACE",
            "UP", "LEFT", "RIGHT", "DOWN", "ENTER", "KEYBOARD", "CTRL", "ALT", "FN", "SPACE",
            "F1", "F2", "F3", "F4", "F5", "F6", "F7", "F8", "F9", "F10", "F11", "F12"));

    private ExtraKeys() {}

    static String[][] load(File home) {
        String value = readExtraKeys(new File(new File(home, ".termux"), "termux.properties"));
        String[][] parsed = value == null ? null : parse(value);
        if (parsed == null || parsed.length == 0) return copyDefault();
        return parsed;
    }

    static String canonical(String name) {
        String trimmed = name.trim();
        String upper = trimmed.toUpperCase(Locale.US);
        switch (upper) {
            case "ESCAPE": return "ESC";
            case "CONTROL": return "CTRL";
            case "RETURN": return "ENTER";
            case "FUNCTION": return "FN";
            case "BACKSPACE": case "BKSP": case "BS": return "BACKSPACE";
            case "DELETE": return "DEL";
            case "PAGEUP": case "PAGE_UP": case "PAGE-UP": case "PAGE UP": return "PGUP";
            case "PAGEDOWN": case "PAGE_DOWN": case "PAGE-DOWN": case "PAGE DOWN": return "PGDN";
            case "LT": return "LEFT";
            case "RT": return "RIGHT";
            case "DN": return "DOWN";
            case "BACKSLASH": return "\\";
            case "QUOTE": return "\"";
            case "APOSTROPHE": return "'";
            default:
                if (trimmed.length() == 1) return trimmed;
                return NAMED.contains(upper) ? upper : trimmed;
        }
    }

    /** A short label that fits the key bar; the full name stays in the description. */
    static String display(String name) {
        switch (name) {
            case "UP": return "↑";
            case "DOWN": return "↓";
            case "LEFT": return "←";
            case "RIGHT": return "→";
            case "ENTER": return "ENTER";
            case "BACKSPACE": return "BKSP";
            case "PGUP": return "PGUP";
            case "PGDN": return "PGDN";
            case "KEYBOARD": return "KBD";
            case "CTRL": return "CTRL";
            case "ALT": return "ALT";
            case "FN": return "FN";
            case "ESC": return "ESC";
            default: return name;
        }
    }

    /** Returns the Android key code for a named key, or 0 for literal text. */
    static int keyCode(String name) {
        switch (name) {
            case "ESC": return android.view.KeyEvent.KEYCODE_ESCAPE;
            case "TAB": return android.view.KeyEvent.KEYCODE_TAB;
            case "HOME": return android.view.KeyEvent.KEYCODE_MOVE_HOME;
            case "END": return android.view.KeyEvent.KEYCODE_MOVE_END;
            case "PGUP": return android.view.KeyEvent.KEYCODE_PAGE_UP;
            case "PGDN": return android.view.KeyEvent.KEYCODE_PAGE_DOWN;
            case "INS": return android.view.KeyEvent.KEYCODE_INSERT;
            case "DEL": return android.view.KeyEvent.KEYCODE_FORWARD_DEL;
            case "BACKSPACE": return android.view.KeyEvent.KEYCODE_DEL;
            case "UP": return android.view.KeyEvent.KEYCODE_DPAD_UP;
            case "DOWN": return android.view.KeyEvent.KEYCODE_DPAD_DOWN;
            case "LEFT": return android.view.KeyEvent.KEYCODE_DPAD_LEFT;
            case "RIGHT": return android.view.KeyEvent.KEYCODE_DPAD_RIGHT;
            case "ENTER": return android.view.KeyEvent.KEYCODE_ENTER;
            default:
                if (name.length() >= 2 && name.charAt(0) == 'F') {
                    try {
                        int number = Integer.parseInt(name.substring(1));
                        if (number >= 1 && number <= 12) {
                            return android.view.KeyEvent.KEYCODE_F1 + number - 1;
                        }
                    } catch (NumberFormatException ignored) {
                    }
                }
                return 0;
        }
    }

    /** Writes the default termux.properties once. Retained for compatibility. */
    static void writeDefault(File home) {
        TermuxProperties.writeDefault(home);
    }

    private static String readExtraKeys(File file) {
        if (!file.isFile()) return null;
        String found = null;
        StringBuilder logical = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new FileInputStream(file), StandardCharsets.UTF_8))) {
            for (String line; (line = reader.readLine()) != null; ) {
                if (logical.length() == 0 && line.startsWith("\uFEFF")) line = line.substring(1);
                if (line.endsWith("\\")) {
                    logical.append(line, 0, line.length() - 1);
                    continue;
                }
                logical.append(line);
                String value = propertyValue(logical.toString(), "extra-keys");
                if (value != null) found = value;
                logical.setLength(0);
            }
            if (logical.length() > 0) {
                String value = propertyValue(logical.toString(), "extra-keys");
                if (value != null) found = value;
            }
        } catch (IOException ignored) {
            return null;
        }
        return found;
    }

    private static String propertyValue(String line, String wanted) {
        String trimmed = line.trim();
        if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("!")) return null;
        int equals = trimmed.indexOf('=');
        if (equals < 0) return null;
        if (!wanted.equals(trimmed.substring(0, equals).trim())) return null;
        return trimmed.substring(equals + 1).trim();
    }

    /** Parses [['ESC','TAB'],['CTRL','C']] with optional whitespace and quoting. */
    static String[][] parse(String value) {
        List<String[]> rows = new ArrayList<>();
        List<String> row = null;
        int i = 0;
        int length = value.length();
        while (i < length && rows.size() < 4) {
            char c = value.charAt(i);
            if (c == '[') {
                if (row == null) row = new ArrayList<>();
                i++;
            } else if (c == ']') {
                if (row != null) {
                    if (!row.isEmpty()) rows.add(row.toArray(new String[0]));
                    row = null;
                }
                i++;
            } else if (c == '\'' || c == '"') {
                char quote = c;
                StringBuilder text = new StringBuilder();
                i++;
                while (i < length && value.charAt(i) != quote) {
                    char ch = value.charAt(i++);
                    if (ch == '\\' && i < length) ch = value.charAt(i++);
                    text.append(ch);
                }
                i++;
                if (row != null && text.length() > 0) row.add(text.toString());
            } else if (c == ',' || Character.isWhitespace(c)) {
                i++;
            } else {
                int start = i;
                while (i < length && ",[]".indexOf(value.charAt(i)) < 0
                        && !Character.isWhitespace(value.charAt(i))) i++;
                if (row != null && i > start) row.add(value.substring(start, i));
            }
        }
        return rows.isEmpty() ? null : rows.toArray(new String[0][]);
    }

    private static String[][] copyDefault() {
        String[][] copy = new String[DEFAULT.length][];
        for (int i = 0; i < DEFAULT.length; i++) copy[i] = DEFAULT[i].clone();
        return copy;
    }
}
