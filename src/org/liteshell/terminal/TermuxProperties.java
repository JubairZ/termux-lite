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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Parses ~/.termux/termux.properties and provides safe single-key updates. */
final class TermuxProperties {
    static final int BELL_VIBRATE = 1;
    static final int BELL_BEEP = 2;
    static final int BELL_IGNORE = 3;

    static final int SHORTCUT_CREATE_SESSION = 1;
    static final int SHORTCUT_NEXT_SESSION = 2;
    static final int SHORTCUT_PREVIOUS_SESSION = 3;
    static final int SHORTCUT_RENAME_SESSION = 4;

    static final class Shortcut {
        final int codePoint;
        final int action;

        Shortcut(int codePoint, int action) {
            this.codePoint = codePoint;
            this.action = action;
        }
    }

    String[][] extraKeys = ExtraKeys.defaultLayout();
    int bellBehaviour = BELL_VIBRATE;
    boolean backIsEscape = false;
    boolean showExtraKeys = true;
    boolean fullscreen = false;
    boolean useBlackUi = false;
    boolean hideSoftKeyboardOnStartup = false;
    boolean terminalCursorBlink = true;
    int marginHorizontalDp = 8;
    int marginVerticalDp = 8;
    final List<Shortcut> shortcuts = new ArrayList<>();
    final Map<String, String> raw = new LinkedHashMap<>();

    TermuxProperties() {}

    static TermuxProperties defaults() {
        return new TermuxProperties();
    }

    static File propertiesFile(File home) {
        File modern = new File(new File(home, ".termux"), "termux.properties");
        if (modern.isFile()) return modern;
        File legacy = new File(new File(home, ".config/termux"), "termux.properties");
        if (legacy.isFile()) return legacy;
        return modern;
    }

    static TermuxProperties load(File home) {
        TermuxProperties result = new TermuxProperties();
        result.raw.putAll(readProperties(propertiesFile(home)));
        Map<String, String> map = result.raw;

        String rawKeys = map.get("extra-keys");
        if (rawKeys != null) {
            String[][] parsed = ExtraKeys.parse(rawKeys);
            if (parsed != null && parsed.length > 0) result.extraKeys = parsed;
        }

        switch (value(map, "bell-character", "vibrate").toLowerCase(Locale.US)) {
            case "beep":
                result.bellBehaviour = BELL_BEEP;
                break;
            case "ignore":
                result.bellBehaviour = BELL_IGNORE;
                break;
            default:
                result.bellBehaviour = BELL_VIBRATE;
                break;
        }

        result.backIsEscape = "escape".equalsIgnoreCase(value(map, "back-key", "back"));
        result.showExtraKeys = parseBoolean(map.get("show-extra-keys"), true);
        result.fullscreen = parseBoolean(map.get("fullscreen"), false);
        result.useBlackUi = parseBoolean(map.get("use-black-ui"), false);
        result.hideSoftKeyboardOnStartup = parseBoolean(
                map.get("hide-soft-keyboard-on-startup"), false);
        result.terminalCursorBlink = parseBoolean(map.get("terminal-cursor-blink"), true);
        result.marginHorizontalDp = clamp(parseInt(map.get("terminal-margin-horizontal"), 8), 0, 32);
        result.marginVerticalDp = clamp(parseInt(map.get("terminal-margin-vertical"), 8), 0, 32);

        parseShortcut(map, "shortcut.create-session", SHORTCUT_CREATE_SESSION, result.shortcuts);
        parseShortcut(map, "shortcut.next-session", SHORTCUT_NEXT_SESSION, result.shortcuts);
        parseShortcut(map, "shortcut.previous-session", SHORTCUT_PREVIOUS_SESSION, result.shortcuts);
        parseShortcut(map, "shortcut.rename-session", SHORTCUT_RENAME_SESSION, result.shortcuts);
        return result;
    }

    int shortcutAction(int codePoint) {
        int lower = Character.toLowerCase(codePoint);
        for (int i = shortcuts.size() - 1; i >= 0; i--) {
            Shortcut shortcut = shortcuts.get(i);
            if (shortcut.codePoint == lower) return shortcut.action;
        }
        return 0;
    }

    static String bellName(int bell) {
        switch (bell) {
            case BELL_BEEP: return "Beep";
            case BELL_IGNORE: return "Ignore";
            default: return "Vibrate";
        }
    }

    static String nextBellValue(int bell) {
        switch (bell) {
            case BELL_VIBRATE: return "beep";
            case BELL_BEEP: return "ignore";
            default: return "vibrate";
        }
    }

    private static String value(Map<String, String> map, String key, String fallback) {
        String found = map.get(key);
        return found == null || found.isEmpty() ? fallback : found;
    }

    private static boolean parseBoolean(String value, boolean fallback) {
        if (value == null) return fallback;
        String lowered = value.trim().toLowerCase(Locale.US);
        if ("true".equals(lowered) || "yes".equals(lowered) || "on".equals(lowered) || "1".equals(lowered)) return true;
        if ("false".equals(lowered) || "no".equals(lowered) || "off".equals(lowered) || "0".equals(lowered)) return false;
        return fallback;
    }

    private static int parseInt(String value, int fallback) {
        if (value == null) return fallback;
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static void parseShortcut(Map<String, String> map, String name, int action,
                                      List<Shortcut> shortcuts) {
        String value = map.get(name);
        if (value == null) return;
        String[] parts = value.toLowerCase(Locale.US).trim().split("\\+");
        if (parts.length != 2 || !"ctrl".equals(parts[0].trim())) return;
        String input = parts[1].trim();
        if (input.isEmpty() || input.length() > 2) return;
        int codePoint;
        if (input.length() == 2) {
            if (!Character.isHighSurrogate(input.charAt(0)) || !Character.isLowSurrogate(input.charAt(1))) return;
            codePoint = Character.toCodePoint(input.charAt(0), input.charAt(1));
        } else {
            codePoint = input.charAt(0);
        }
        shortcuts.add(new Shortcut(codePoint, action));
    }

    static Map<String, String> readProperties(File file) {
        Map<String, String> result = new LinkedHashMap<>();
        if (!file.isFile()) return result;
        StringBuilder logical = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new FileInputStream(file), StandardCharsets.UTF_8))) {
            for (String line; (line = reader.readLine()) != null; ) {
                if (logical.length() == 0 && line.startsWith("\uFEFF")) line = line.substring(1);
                if (endsWithContinuation(line)) {
                    logical.append(line, 0, line.length() - 1);
                    continue;
                }
                logical.append(line);
                parseLogicalLine(logical.toString(), result);
                logical.setLength(0);
            }
            if (logical.length() > 0) parseLogicalLine(logical.toString(), result);
        } catch (IOException ignored) {
            return result;
        }
        return result;
    }

    private static void parseLogicalLine(String line, Map<String, String> result) {
        String trimmed = line.trim();
        if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("!")) return;
        int equals = trimmed.indexOf('=');
        if (equals <= 0) return;
        String key = trimmed.substring(0, equals).trim();
        String value = trimmed.substring(equals + 1).trim();
        if (!key.isEmpty()) result.put(key, value);
    }

    /** Writes the default file once with commented documentation of supported properties. */
    static void writeDefault(File home) {
        File dir = new File(home, ".termux");
        File file = new File(dir, "termux.properties");
        if (file.isFile()) return;
        File legacy = new File(new File(home, ".config/termux"), "termux.properties");
        if (legacy.isFile()) return;
        if (!dir.isDirectory() && !dir.mkdirs()) return;
        try (Writer writer = new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8)) {
            writer.write("# Termux Full configuration. Edit and run termux-reload-settings\n");
            writer.write("# (or restart the app) to reload.\n\n");
            writer.write("# Extra keys shown above the keyboard (up to 4 rows, max 9 keys per row):\n");
            writer.write("extra-keys = " + ExtraKeys.defaultValue() + "\n\n");
            writer.write("# Bell character: vibrate, beep or ignore\n");
            writer.write("# bell-character = vibrate\n\n");
            writer.write("# Hardware/gesture back key: back or escape\n");
            writer.write("# back-key = back\n\n");
            writer.write("# Keyboard shortcuts (Ctrl + key):\n");
            writer.write("# shortcut.create-session = ctrl+n\n");
            writer.write("# shortcut.next-session = ctrl+]\n");
            writer.write("# shortcut.previous-session = ctrl+[\n");
            writer.write("# shortcut.rename-session = ctrl+r\n\n");
            writer.write("# Show or hide the extra-key bar:\n");
            writer.write("# show-extra-keys = true\n\n");
            writer.write("# Start in fullscreen mode:\n");
            writer.write("# fullscreen = false\n\n");
            writer.write("# Terminal margins in dp (0-32):\n");
            writer.write("# terminal-margin-horizontal = 8\n");
            writer.write("# terminal-margin-vertical = 8\n\n");
            writer.write("# Use a pure black UI chrome:\n");
            writer.write("# use-black-ui = false\n\n");
            writer.write("# Keep the soft keyboard hidden on startup:\n");
            writer.write("# hide-soft-keyboard-on-startup = false\n\n");
            writer.write("# Fonts and colors live in the same directory:\n");
            writer.write("#   ~/.termux/font.ttf          terminal monospace font\n");
            writer.write("#   ~/.termux/colors.properties terminal color scheme\n");
            writer.write("# Change them from Terminal details or run termux-reload-settings.\n");
        } catch (IOException ignored) {
        }
    }

    static String readText(File home) throws IOException {
        writeDefault(home);
        File file = propertiesFile(home);
        if (!file.isFile() || file.length() > 512 * 1024) throw new IOException("Properties file missing or too large");
        StringBuilder text = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new FileInputStream(file), StandardCharsets.UTF_8))) {
            for (String line; (line = reader.readLine()) != null; ) text.append(line).append('\n');
        }
        return text.toString();
    }

    static void writeText(File home, String text) throws IOException {
        if (text == null) throw new IOException("No content");
        if (text.length() > 512 * 1024) throw new IOException("Properties file too large");
        File file = propertiesFile(home);
        File dir = file.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create " + dir);
        File temp = File.createTempFile("termux-props", ".tmp", dir);
        try {
            try (Writer writer = new OutputStreamWriter(new FileOutputStream(temp), StandardCharsets.UTF_8)) {
                writer.write(text);
            }
            if (file.exists() && !file.delete()) throw new IOException("Cannot replace " + file);
            if (!temp.renameTo(file)) throw new IOException("Cannot save " + file);
        } finally {
            if (temp.exists()) temp.delete();
        }
    }

    /** Updates one property in place, preserving all other lines and comments. */
    static void writeValue(File home, String key, String value) throws IOException {
        writeDefault(home);
        File file = propertiesFile(home);
        File dir = file.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create " + dir);
        List<String> lines = new ArrayList<>();
        if (file.isFile()) {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    new FileInputStream(file), StandardCharsets.UTF_8))) {
                for (String line; (line = reader.readLine()) != null; ) lines.add(line);
            }
        }
        boolean replaced = false;
        List<String> output = new ArrayList<>(lines.size() + 1);
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            String trimmed = line.trim();
            boolean matched = false;
            int equals = trimmed.indexOf('=');
            if (!trimmed.isEmpty() && !trimmed.startsWith("#") && !trimmed.startsWith("!")
                    && equals > 0 && key.equals(trimmed.substring(0, equals).trim())) {
                matched = true;
            }
            if (matched) {
                if (!replaced) {
                    output.add(key + " = " + value);
                    replaced = true;
                }
                // Skip continuation lines belonging to the replaced property.
                while (i + 1 < lines.size() && endsWithContinuation(lines.get(i))) i++;
            } else {
                output.add(line);
            }
        }
        if (!replaced) output.add(key + " = " + value);
        StringBuilder builder = new StringBuilder();
        for (String line : output) builder.append(line).append('\n');
        File temp = File.createTempFile("termux-props", ".tmp", dir);
        try {
            try (Writer writer = new OutputStreamWriter(new FileOutputStream(temp), StandardCharsets.UTF_8)) {
                writer.write(builder.toString());
            }
            if (file.exists() && !file.delete()) throw new IOException("Cannot replace " + file);
            if (!temp.renameTo(file)) throw new IOException("Cannot save " + file);
        } finally {
            if (temp.exists()) temp.delete();
        }
    }

    private static boolean endsWithContinuation(String line) {
        int count = 0;
        for (int i = line.length() - 1; i >= 0 && line.charAt(i) == '\\'; i--) count++;
        return (count & 1) == 1;
    }
}
