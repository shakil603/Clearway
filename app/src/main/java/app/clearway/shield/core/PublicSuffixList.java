package app.clearway.shield.core;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

/** Small public-suffix matcher (Mozilla Public License list). Wildcard and exception rules supported. */
public final class PublicSuffixList {
    private final Set<String> rules = new HashSet<>(16384);
    private final Set<String> exceptions = new HashSet<>(256);

    public PublicSuffixList(InputStream in) throws Exception {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("//")) continue;
                if (line.startsWith("!")) { exceptions.add(line.substring(1)); continue; }
                rules.add(line);
            }
        }
    }

    /** Number of labels in the public suffix for this hostname array. */
    public int publicSuffixLabels(String[] parts) {
        String host = String.join(".", parts);
        for (int i = 0; i < parts.length; i++) {
            String candidate = String.join(".", java.util.Arrays.copyOfRange(parts, i, parts.length));
            if (exceptions.contains(candidate)) return parts.length - i - 1;
        }
        int best = 1;
        for (int i = 0; i < parts.length; i++) {
            String candidate = String.join(".", java.util.Arrays.copyOfRange(parts, i, parts.length));
            if (rules.contains(candidate)) best = Math.max(best, parts.length - i);
            int dot = candidate.indexOf('.');
            if (dot > 0) {
                String wildcard = "*" + candidate.substring(dot);
                if (rules.contains(wildcard)) best = Math.max(best, parts.length - i);
            }
        }
        return Math.max(1, Math.min(best, parts.length - 1));
    }
}
