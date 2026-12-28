package com.prtsnote.airdrop.config;

import com.mojang.logging.LogUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

/** Zero-dependency TOML config helper matching Forge's .toml file schema and value .get() API. */
public final class TomlConfig {
    private final List<Entry<?>> entries = new ArrayList<>();
    private final Map<String, Entry<?>> byKey = new LinkedHashMap<>();
    private volatile boolean loaded;

    public boolean isLoaded() {
        return loaded;
    }

    public BooleanValue define(String section, String key, String comment, boolean defaultValue) {
        return register(new BooleanValue(section, key, comment, defaultValue));
    }

    public IntValue defineInRange(String section, String key, String comment, int defaultValue, int min, int max) {
        return register(new IntValue(section, key, comment, defaultValue, min, max));
    }

    public DoubleValue defineInRange(String section, String key, String comment, double defaultValue, double min, double max) {
        return register(new DoubleValue(section, key, comment, defaultValue, min, max));
    }

    public <E extends Enum<E>> EnumValue<E> defineEnum(String section, String key, String comment, E defaultValue, Class<E> type) {
        return register(new EnumValue<>(section, key, comment, defaultValue, type));
    }

    public ConfigValue<String> defineString(String section, String key, String comment, String defaultValue, Predicate<Object> validator) {
        StringValue entry = new StringValue(section, key, comment, defaultValue, validator);
        entries.add(entry);
        byKey.put(entry.fullKey(), entry);
        return entry;
    }

    public ConfigValue<List<? extends String>> defineStringList(String section, String key, String comment,
                                                                List<String> defaultValue, Predicate<Object> elementValidator) {
        StringListValue entry = new StringListValue(section, key, comment, List.copyOf(defaultValue), elementValidator);
        entries.add(entry);
        byKey.put(entry.fullKey(), entry);
        return entry;
    }

    private <T extends Entry<?>> T register(T entry) {
        entries.add(entry);
        byKey.put(entry.fullKey(), entry);
        return entry;
    }

    public synchronized void load(Path path) {
        String original;
        try {
            original = Files.readString(path, StandardCharsets.UTF_8);
        } catch (NoSuchFileException missing) {
            original = null;
        } catch (IOException error) {
            LogUtils.getLogger().error("Cannot read config {}; leaving the file untouched", path, error);
            return;
        }

        Document document = parse(original == null ? "" : original);
        Map<String, List<Entry<?>>> missing = new LinkedHashMap<>();
        for (Entry<?> entry : entries) {
            String raw = document.values.get(entry.fullKey());
            if (raw == null) {
                entry.reset();
                missing.computeIfAbsent(entry.section, ignored -> new ArrayList<>()).add(entry);
            } else if (!entry.tryParse(raw)) {
                LogUtils.getLogger().warn("Invalid value for {} in {}; keeping default {}",
                        entry.fullKey(), path, entry.formatDefault());
                entry.reset();
            }
        }
        loaded = true;
        if (missing.isEmpty()) return;
        if (!document.safeToExtend) {
            LogUtils.getLogger().warn("Cannot safely extend {}; using defaults for missing keys", path);
            return;
        }
        try {
            String updated = document.insert(missing);
            if (original == null) {
                if (path.getParent() != null) Files.createDirectories(path.getParent());
                Files.writeString(path, updated, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
            } else {
                replaceWithBackup(path.toRealPath(), original, updated);
            }
        } catch (IOException error) {
            LogUtils.getLogger().error("Could not add missing settings to {}", path, error);
        }
    }

    private static void replaceWithBackup(Path path, String original, String updated) throws IOException {
        Path temp = Files.createTempFile(path.getParent(), path.getFileName().toString() + ".", ".tmp");
        try {
            Files.writeString(temp, updated, StandardCharsets.UTF_8);
            if (!Files.readString(path, StandardCharsets.UTF_8).equals(original)) {
                throw new IOException("Configuration changed while loading");
            }
            Path backup = path.resolveSibling(path.getFileName() + ".bak");
            for (int i = 1; Files.exists(backup); i++) {
                backup = path.resolveSibling(path.getFileName() + ".bak." + i);
            }
            Files.copy(path, backup);
            Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    // Keep the source text verbatim. Offsets are measured before stripping comments or joining arrays.
    private record Document(String source, Map<String, String> values, Map<String, Integer> ends,
                            boolean safeToExtend) {
        String insert(Map<String, List<Entry<?>>> missing) {
            String newline = source.contains("\r\n") ? "\r\n" : "\n";
            StringBuilder out = new StringBuilder();
            int cursor = 0;
            for (var section : ends.entrySet()) {
                int end = section.getValue();
                out.append(source, cursor, end);
                cursor = end;
                var additions = missing.remove(section.getKey());
                if (additions != null) appendEntries(out, additions, newline);
            }
            for (var section : missing.entrySet()) {
                if (!out.isEmpty()) out.append(newline);
                out.append('[').append(section.getKey()).append(']').append(newline);
                appendEntries(out, section.getValue(), newline);
            }
            return out.toString();
        }

        private static void appendEntries(StringBuilder out, List<Entry<?>> additions, String newline) {
            if (!out.isEmpty() && out.charAt(out.length() - 1) != '\n') out.append(newline);
            for (Entry<?> entry : additions) {
                if (entry.comment != null && !entry.comment.isBlank()) {
                    for (String line : entry.comment.split("\n")) out.append("# ").append(line).append(newline);
                }
                out.append(entry.key).append(" = ").append(entry.formatValue()).append(newline);
            }
        }
    }

    private static Document parse(String content) {
        Map<String, String> values = new LinkedHashMap<>();
        Map<String, Integer> ends = new LinkedHashMap<>();
        String section = "";
        boolean safe = true;
        int offset = content.startsWith("\uFEFF") ? 1 : 0;
        String[] lines = content.substring(offset).split("(?<=\n)|(?<=\r)(?!\n)");
        for (int i = 0; i < lines.length; i++) {
            int start = offset;
            offset += lines[i].length();
            String line = stripComment(lines[i]).trim();
            if (line.isEmpty()) continue;
            // Never guess insertion points in unsupported TOML syntax or incomplete files.
            if (line.contains("\"\"\"") || line.contains("'''")) safe = false;
            if (line.startsWith("[") && line.endsWith("]")) {
                if (ends.put(section, start) != null) safe = false;
                section = line.substring(1, line.length() - 1).trim();
                if (!section.matches("[A-Za-z0-9_.-]+")) safe = false;
                continue;
            }
            int eq = line.indexOf('=');
            if (eq <= 0) {
                safe = false;
                continue;
            }
            String key = line.substring(0, eq).trim();
            String value = line.substring(eq + 1).trim();
            if (!key.matches("[A-Za-z0-9_-]+") || value.isEmpty()) safe = false;
            if (value.startsWith("[") && !hasMatchingBracket(value)) {
                StringBuilder multi = new StringBuilder(value);
                while (i + 1 < lines.length && !hasMatchingBracket(multi.toString())) {
                    offset += lines[++i].length();
                    String next = stripComment(lines[i]).trim();
                    if (!next.isEmpty()) multi.append(' ').append(next);
                }
                value = multi.toString();
                if (!hasMatchingBracket(value)) safe = false;
            }
            String fullKey = section.isEmpty() ? key : section + "." + key;
            if (values.put(fullKey, value) != null) safe = false;
        }
        if (ends.put(section, content.length()) != null) safe = false;
        return new Document(content, values, ends, safe);
    }

    private static String stripComment(String line) {
        boolean inQuote = false;
        boolean escaped = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (escaped) {
                escaped = false;
            } else if (c == '\\' && inQuote) {
                escaped = true;
            } else if (c == '"') {
                inQuote = !inQuote;
            } else if (c == '#' && !inQuote) {
                return line.substring(0, i);
            }
        }
        return line;
    }

    private static boolean hasMatchingBracket(String text) {
        int depth = 0;
        boolean inQuote = false;
        boolean escaped = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (escaped) {
                escaped = false;
            } else if (c == '\\' && inQuote) {
                escaped = true;
            } else if (c == '"') {
                inQuote = !inQuote;
            } else if (!inQuote) {
                if (c == '[') depth++;
                else if (c == ']') depth--;
            }
        }
        return depth <= 0;
    }

    private static String unquote(String raw) {
        String trimmed = raw.trim();
        if (trimmed.length() >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            StringBuilder out = new StringBuilder();
            boolean escaped = false;
            for (int i = 1; i < trimmed.length() - 1; i++) {
                char c = trimmed.charAt(i);
                if (escaped) {
                    out.append(switch (c) {
                        case 'n' -> '\n';
                        case 't' -> '\t';
                        case 'r' -> '\r';
                        case '\\' -> '\\';
                        case '"' -> '"';
                        default -> c;
                    });
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else {
                    out.append(c);
                }
            }
            return out.toString();
        }
        return null;
    }

    private static String quote(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t") + "\"";
    }

    public abstract static class ConfigValue<T> {
        public abstract T get();
    }

    abstract static class Entry<T> extends ConfigValue<T> {
        final String section;
        final String key;
        final String comment;
        final T defaultValue;
        volatile T value;

        Entry(String section, String key, String comment, T defaultValue) {
            this.section = section == null ? "" : section;
            this.key = key;
            this.comment = comment;
            this.defaultValue = defaultValue;
            this.value = defaultValue;
        }

        String fullKey() {
            return section.isEmpty() ? key : section + "." + key;
        }

        @Override
        public T get() {
            return value;
        }

        void reset() {
            value = defaultValue;
        }

        abstract boolean tryParse(String raw);
        abstract String formatValue();

        String formatDefault() {
            return String.valueOf(defaultValue);
        }
    }

    public static final class BooleanValue extends Entry<Boolean> {
        BooleanValue(String section, String key, String comment, boolean defaultValue) {
            super(section, key, comment, defaultValue);
        }

        @Override
        boolean tryParse(String raw) {
            String trimmed = raw.trim().toLowerCase(Locale.ROOT);
            if ("true".equals(trimmed)) { value = true; return true; }
            if ("false".equals(trimmed)) { value = false; return true; }
            return false;
        }

        @Override
        String formatValue() {
            return Boolean.toString(value);
        }
    }

    public static final class IntValue extends Entry<Integer> {
        private final int min;
        private final int max;

        IntValue(String section, String key, String comment, int defaultValue, int min, int max) {
            super(section, key, comment, defaultValue);
            this.min = min;
            this.max = max;
        }

        @Override
        boolean tryParse(String raw) {
            try {
                int parsed = Integer.parseInt(raw.trim().replace("_", ""));
                if (parsed < min || parsed > max) return false;
                value = parsed;
                return true;
            } catch (NumberFormatException ignored) {
                return false;
            }
        }

        @Override
        String formatValue() {
            return Integer.toString(value);
        }
    }

    public static final class DoubleValue extends Entry<Double> {
        private final double min;
        private final double max;

        DoubleValue(String section, String key, String comment, double defaultValue, double min, double max) {
            super(section, key, comment, defaultValue);
            this.min = min;
            this.max = max;
        }

        @Override
        boolean tryParse(String raw) {
            try {
                double parsed = Double.parseDouble(raw.trim().replace("_", ""));
                if (!Double.isFinite(parsed) || parsed < min || parsed > max) return false;
                value = parsed;
                return true;
            } catch (NumberFormatException ignored) {
                return false;
            }
        }

        @Override
        String formatValue() {
            return Double.toString(value);
        }
    }

    public static final class EnumValue<E extends Enum<E>> extends Entry<E> {
        private final Class<E> type;

        EnumValue(String section, String key, String comment, E defaultValue, Class<E> type) {
            super(section, key, comment, defaultValue);
            this.type = type;
        }

        @Override
        boolean tryParse(String raw) {
            String text = unquote(raw);
            if (text == null) text = raw.trim();
            for (E candidate : type.getEnumConstants()) {
                if (candidate.name().equalsIgnoreCase(text)) {
                    value = candidate;
                    return true;
                }
            }
            return false;
        }

        @Override
        String formatValue() {
            return quote(value.name());
        }
    }

    private static final class StringValue extends Entry<String> {
        private final Predicate<Object> validator;

        StringValue(String section, String key, String comment, String defaultValue, Predicate<Object> validator) {
            super(section, key, comment, defaultValue);
            this.validator = validator;
        }

        @Override
        boolean tryParse(String raw) {
            String parsed = unquote(raw);
            if (parsed == null || (validator != null && !validator.test(parsed))) return false;
            value = parsed;
            return true;
        }

        @Override
        String formatValue() {
            return quote(value);
        }
    }

    private static final class StringListValue extends Entry<List<? extends String>> {
        private final Predicate<Object> elementValidator;

        StringListValue(String section, String key, String comment, List<String> defaultValue, Predicate<Object> elementValidator) {
            super(section, key, comment, defaultValue);
            this.elementValidator = elementValidator;
        }

        @Override
        boolean tryParse(String raw) {
            String trimmed = raw.trim();
            if (!trimmed.startsWith("[") || !trimmed.endsWith("]")) return false;
            String body = trimmed.substring(1, trimmed.length() - 1).trim();
            if (body.isEmpty()) {
                value = List.of();
                return true;
            }
            List<String> items = new ArrayList<>();
            int start = 0;
            boolean inQuote = false;
            boolean escaped = false;
            for (int i = 0; i <= body.length(); i++) {
                boolean end = i == body.length();
                char c = end ? ',' : body.charAt(i);
                if (!end) {
                    if (escaped) { escaped = false; continue; }
                    if (c == '\\' && inQuote) { escaped = true; continue; }
                    if (c == '"') { inQuote = !inQuote; continue; }
                }
                if (!inQuote && c == ',') {
                    String token = body.substring(start, i).trim();
                    start = i + 1;
                    if (token.isEmpty()) continue;
                    String parsed = unquote(token);
                    if (parsed == null || (elementValidator != null && !elementValidator.test(parsed))) return false;
                    items.add(parsed);
                }
            }
            value = List.copyOf(items);
            return true;
        }

        @Override
        String formatValue() {
            StringBuilder out = new StringBuilder("[");
            for (int i = 0; i < value.size(); i++) {
                if (i > 0) out.append(", ");
                out.append(quote(value.get(i)));
            }
            return out.append(']').toString();
        }
    }
}
