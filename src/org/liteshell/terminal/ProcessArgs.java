package org.liteshell.terminal;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Builds process argv for terminal sessions the same way official Termux does. */
final class ProcessArgs {
    private ProcessArgs() {}

    /**
     * The file to execute may be an ELF binary, a script with a shebang such as
     * {@code #!/bin/sh} (mapped to {@code $PREFIX/bin/sh}) or a script without
     * a shebang (executed with {@code $PREFIX/bin/sh}).
     */
    static String[] setup(String fileToExecute, String[] args, String prefix) {
        String interpreter = null;
        try {
            File file = new File(fileToExecute);
            try (FileInputStream in = new FileInputStream(file)) {
                byte[] buffer = new byte[256];
                int bytesRead = in.read(buffer);
                if (bytesRead > 4) {
                    if (buffer[0] == 0x7F && buffer[1] == 'E' && buffer[2] == 'L' && buffer[3] == 'F') {
                        // ELF executable: run directly.
                    } else if (buffer[0] == '#' && buffer[1] == '!') {
                        StringBuilder builder = new StringBuilder();
                        for (int i = 2; i < bytesRead; i++) {
                            char c = (char) buffer[i];
                            if (c == ' ' || c == '\t' || c == '\n' || c == '\r') {
                                if (builder.length() == 0) {
                                    // Skip whitespace after shebang.
                                } else {
                                    String executable = builder.toString();
                                    if (executable.startsWith("/usr") || executable.startsWith("/bin")) {
                                        String[] parts = executable.split("/");
                                        String binary = parts[parts.length - 1];
                                        interpreter = prefix + "/bin/" + binary;
                                    }
                                    break;
                                }
                            } else {
                                builder.append(c);
                            }
                        }
                    } else {
                        interpreter = prefix + "/bin/sh";
                    }
                }
            }
        } catch (IOException ignored) {
            // Fall back to executing the file directly below.
        }

        List<String> result = new ArrayList<>();
        if (interpreter != null) result.add(interpreter);
        result.add(fileToExecute);
        if (args != null) Collections.addAll(result, args);
        return result.toArray(new String[0]);
    }
}
