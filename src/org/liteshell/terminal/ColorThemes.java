package org.liteshell.terminal;

import com.termux.terminal.TerminalColorScheme;
import com.termux.terminal.TerminalColors;
import com.termux.terminal.TextStyle;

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
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;

/** Built-in color themes and ~/.termux/colors.properties handling. */
final class ColorThemes {
    static final class Theme {
        final String name;
        final String background;
        final String foreground;
        final String cursor;
        final String[] ansi;

        Theme(String name, String background, String foreground, String cursor, String[] ansi) {
            this.name = name;
            this.background = background;
            this.foreground = foreground;
            this.cursor = cursor;
            this.ansi = ansi;
        }
    }

    private static final String[] STANDARD_ANSI = {
            "#000000", "#cd0000", "#00cd00", "#cdcd00",
            "#6495ed", "#cd00cd", "#00cdcd", "#e5e5e5",
            "#7f7f7f", "#ff0000", "#00ff00", "#ffff00",
            "#5c5cff", "#ff00ff", "#00ffff", "#ffffff"
    };

    static final Theme[] PRESETS = {
            new Theme("Midnight (default)", "#0b1016", "#e0e9f2", "#59e2bb", STANDARD_ANSI),
            new Theme("Termux Classic", "#000000", "#ffffff", "#a9aaa9", STANDARD_ANSI),
            new Theme("AMOLED Black", "#000000", "#f2f2f2", "#59e2bb", new String[]{
                    "#000000", "#ff5f5f", "#5fff87", "#ffff5f",
                    "#5f87ff", "#ff5fff", "#5fffff", "#e0e0e0",
                    "#7f7f7f", "#ff6b6b", "#7dff9b", "#ffff7d",
                    "#7d9bff", "#ff7dff", "#7dffff", "#ffffff"
            }),
            new Theme("Solarized Dark", "#002b36", "#839496", "#93a1a1", new String[]{
                    "#073642", "#dc322f", "#859900", "#b58900",
                    "#268bd2", "#d33682", "#2aa198", "#eee8d5",
                    "#002b36", "#cb4b16", "#586e75", "#657b83",
                    "#839496", "#6c71c4", "#93a1a1", "#fdf6e3"
            }),
            new Theme("Dracula", "#282a36", "#f8f8f2", "#bd93f9", new String[]{
                    "#21222c", "#ff5555", "#50fa7b", "#f1fa8c",
                    "#bd93f9", "#ff79c6", "#8be9fd", "#f8f8f2",
                    "#6272a4", "#ff6e6e", "#69ff94", "#ffffa5",
                    "#d6acff", "#ff92df", "#a4ffff", "#ffffff"
            }),
            new Theme("Nord", "#2e3440", "#d8dee9", "#88c0d0", new String[]{
                    "#3b4252", "#bf616a", "#a3be8c", "#ebcb8b",
                    "#81a1c1", "#b48ead", "#88c0d0", "#e5e9f0",
                    "#4c566a", "#bf616a", "#a3be8c", "#ebcb8b",
                    "#81a1c1", "#b48ead", "#8fbcbb", "#eceff4"
            }),
            new Theme("Gruvbox Dark", "#282828", "#ebdbb2", "#fe8019", new String[]{
                    "#282828", "#cc241d", "#98971a", "#d79921",
                    "#458588", "#b16286", "#689d6a", "#a89984",
                    "#928374", "#fb4934", "#b8bb26", "#fabd2f",
                    "#83a598", "#d3869b", "#8ec07c", "#ebdbb2"
            }),
            new Theme("One Dark", "#282c34", "#abb2bf", "#61afef", new String[]{
                    "#1e2127", "#e06c75", "#98c379", "#e5c07b",
                    "#61afef", "#c678dd", "#56b6c2", "#abb2bf",
                    "#5c6370", "#e06c75", "#98c379", "#e5c07b",
                    "#61afef", "#c678dd", "#56b6c2", "#ffffff"
            }),
            new Theme("Light", "#ffffff", "#1f2328", "#0969da", new String[]{
                    "#24292f", "#cf222e", "#116329", "#4d2d00",
                    "#0969da", "#8250df", "#1b7c83", "#6e7781",
                    "#57606a", "#a40e26", "#1a7f37", "#633c01",
                    "#218bff", "#a475f9", "#3192aa", "#8c959f"
            }),
            new Theme("High Contrast", "#000000", "#ffffff", "#ffff00", new String[]{
                    "#000000", "#ff0000", "#00ff00", "#ffff00",
                    "#0000ff", "#ff00ff", "#00ffff", "#ffffff",
                    "#808080", "#ff0000", "#00ff00", "#ffff00",
                    "#0000ff", "#ff00ff", "#00ffff", "#ffffff"
            })
    };

    private ColorThemes() {}

    static File colorsFile(File home) {
        return new File(new File(home, ".termux"), "colors.properties");
    }

    static String[] names() {
        String[] names = new String[PRESETS.length];
        for (int i = 0; i < PRESETS.length; i++) names[i] = PRESETS[i].name;
        return names;
    }

    static Properties defaultProperties() {
        return propertiesOf(PRESETS[0]);
    }

    static Properties propertiesOf(Theme theme) {
        Properties props = new Properties();
        props.setProperty("foreground", theme.foreground);
        props.setProperty("background", theme.background);
        props.setProperty("cursor", theme.cursor);
        for (int i = 0; i < theme.ansi.length && i < 16; i++) {
            props.setProperty("color" + i, theme.ansi[i]);
        }
        return props;
    }

    static Properties read(File file) throws IOException {
        Properties props = new Properties();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new FileInputStream(file), StandardCharsets.UTF_8))) {
            props.load(reader);
        }
        return props;
    }

    /** Reads an InputStream into Properties, with a size limit. */
    static Properties readLimited(java.io.InputStream in, int maxBytes) throws IOException {
        if (in == null) throw new IOException("Cannot open file");
        try (java.io.InputStream source = in;
             java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int total = 0;
            for (int n; (n = source.read(buffer)) != -1; ) {
                total += n;
                if (total > maxBytes) throw new IOException("File too large");
                out.write(buffer, 0, n);
            }
            if (total == 0) throw new IOException("Empty file");
            Properties props = new Properties();
            props.load(new BufferedReader(new InputStreamReader(
                    new java.io.ByteArrayInputStream(out.toByteArray()), StandardCharsets.UTF_8)));
            return props;
        }
    }

    static void validate(Properties props) {
        TerminalColorScheme scheme = new TerminalColorScheme();
        scheme.updateWith(props);
    }

    static Properties sanitizeForSave(Properties props) {
        Properties result = new Properties();
        for (Map.Entry<Object, Object> entry : props.entrySet()) {
            String key = String.valueOf(entry.getKey());
            String value = String.valueOf(entry.getValue());
            if ("foreground".equals(key) || "background".equals(key) || "cursor".equals(key)) {
                result.setProperty(key, value);
            } else if (key.startsWith("color")) {
                try {
                    int index = Integer.parseInt(key.substring(5));
                    if (index >= 0 && index <= 255) result.setProperty(key, value);
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return result;
    }

    static String serialize(Properties props) {
        Properties clean = sanitizeForSave(props);
        StringBuilder builder = new StringBuilder();
        builder.append("foreground=").append(clean.getProperty("foreground", PRESETS[0].foreground)).append('\n');
        builder.append("background=").append(clean.getProperty("background", PRESETS[0].background)).append('\n');
        builder.append("cursor=").append(clean.getProperty("cursor", PRESETS[0].cursor)).append('\n');
        TreeMap<Integer, String> colors = new TreeMap<>();
        for (Map.Entry<Object, Object> entry : clean.entrySet()) {
            String key = String.valueOf(entry.getKey());
            if (key.startsWith("color")) {
                try {
                    colors.put(Integer.parseInt(key.substring(5)), String.valueOf(entry.getValue()));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        for (Map.Entry<Integer, String> entry : colors.entrySet()) {
            builder.append("color").append(entry.getKey()).append('=').append(entry.getValue()).append('\n');
        }
        return builder.toString();
    }

    static String readText(File home) throws IOException {
        File file = colorsFile(home);
        if (file.isFile()) {
            if (file.length() > 512 * 1024) throw new IOException("Colors file too large");
            StringBuilder builder = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    new FileInputStream(file), StandardCharsets.UTF_8))) {
                for (String line; (line = reader.readLine()) != null; ) builder.append(line).append('\n');
            }
            return builder.toString();
        }
        return "# Termux Full colors.properties\n" + serialize(propertiesFromCurrent());
    }

    static void writeProperties(File home, Properties props) throws IOException {
        Properties clean = sanitizeForSave(props);
        validate(clean);
        File file = colorsFile(home);
        File dir = file.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create " + dir);
        StringBuilder builder = new StringBuilder();
        builder.append("# Generated by Termux Full. Edit with care or use Terminal details.\n");
        builder.append(serialize(clean));
        File temp = File.createTempFile("colors", ".tmp", dir);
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

    static void applyTheme(File home, int index) throws IOException {
        writeProperties(home, propertiesOf(PRESETS[index]));
    }

    /** Applies the theme file or the default Midnight scheme. Returns false if file invalid. */
    static boolean applyFromFile(File home) {
        File file = colorsFile(home);
        Properties props = defaultProperties();
        if (file.isFile()) {
            try {
                Properties loaded = sanitizeForSave(read(file));
                // Validate without mutating the global scheme first.
                validate(loaded);
                props = loaded;
            } catch (IOException | RuntimeException invalid) {
                TerminalColors.COLOR_SCHEME.updateWith(defaultProperties());
                return false;
            }
        }
        TerminalColors.COLOR_SCHEME.updateWith(props);
        return true;
    }

    /** Returns a copy of the currently active default colors as properties. */
    static Properties propertiesFromCurrent() {
        Properties props = new Properties();
        int[] current = TerminalColors.COLOR_SCHEME.mDefaultColors;
        props.setProperty("foreground", toHex(current[TextStyle.COLOR_INDEX_FOREGROUND]));
        props.setProperty("background", toHex(current[TextStyle.COLOR_INDEX_BACKGROUND]));
        props.setProperty("cursor", toHex(current[TextStyle.COLOR_INDEX_CURSOR]));
        for (int i = 0; i < 16; i++) props.setProperty("color" + i, toHex(current[i]));
        return props;
    }

    static void reset(File home) {
        File file = colorsFile(home);
        if (file.isFile()) file.delete();
        TerminalColors.COLOR_SCHEME.updateWith(defaultProperties());
    }

    static boolean hasCustomFile(File home) {
        return colorsFile(home).isFile();
    }

    static String currentThemeName() {
        int[] current = TerminalColors.COLOR_SCHEME.mDefaultColors;
        int bg = current[TextStyle.COLOR_INDEX_BACKGROUND];
        int fg = current[TextStyle.COLOR_INDEX_FOREGROUND];
        int cursor = current[TextStyle.COLOR_INDEX_CURSOR];
        for (Theme theme : PRESETS) {
            int tBg = (int) Long.parseLong(theme.background.substring(1), 16) | 0xff000000;
            int tFg = (int) Long.parseLong(theme.foreground.substring(1), 16) | 0xff000000;
            int tCursor = (int) Long.parseLong(theme.cursor.substring(1), 16) | 0xff000000;
            if (bg != tBg || fg != tFg || cursor != tCursor) continue;
            // compare first 16 ANSI colors if current scheme has them
            boolean matches = true;
            for (int i = 0; i < theme.ansi.length && i < 16; i++) {
                int color = (int) Long.parseLong(theme.ansi[i].substring(1), 16) | 0xff000000;
                if (current[i] != color) {
                    matches = false;
                    break;
                }
            }
            if (matches) return theme.name;
        }
        return "Custom colors.properties";
    }

    static String toHex(int color) {
        return String.format("#%06x", color & 0xffffff);
    }

    /** Parses #RGB or #RRGGBB. Returns 0 on invalid input. */
    static int parseHex(String text) {
        if (text == null) return 0;
        String value = text.trim();
        if (value.startsWith("#")) value = value.substring(1);
        if (value.length() == 3) {
            value = "" + value.charAt(0) + value.charAt(0)
                    + value.charAt(1) + value.charAt(1)
                    + value.charAt(2) + value.charAt(2);
        }
        if (value.length() != 6) return 0;
        try {
            return 0xff000000 | Integer.parseInt(value, 16);
        } catch (NumberFormatException invalid) {
            return 0;
        }
    }
}
