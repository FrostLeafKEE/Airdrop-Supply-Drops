package com.prtsnote.airdrop.config;

import com.mojang.logging.LogUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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
        Map<String, String> parsed = new LinkedHashMap<>();
        boolean exists = Files.exists(path);
        if (exists) {
            try {
                parsed = parse(Files.readString(path, StandardCharsets.UTF_8));
            } catch (IOException error) {
                LogUtils.getLogger().error("Failed to read config {}; using defaults", path, error);
            }
        }
        boolean missingKey = false;
        for (Entry<?> entry : entries) {
            String raw = parsed.get(entry.fullKey());
            if (raw == null) {
                entry.reset();
                missingKey = true;
            } else if (!entry.tryParse(raw)) {
                LogUtils.getLogger().warn("Invalid value for {} in {}; keeping default {}",
                        entry.fullKey(), path, entry.formatDefault());
                entry.reset();
            }
        }
        loaded = true;
        if (!exists || missingKey) {
            save(path);
        }
    }

    public synchronized void save(Path path) {
        try {
            if (path.getParent() != null) Files.createDirectories(path.getParent());
            Files.writeString(path, format(), StandardCharsets.UTF_8);
        } catch (IOException error) {
            LogUtils.getLogger().error("Failed to write config {}", path, error);
        }
    }

    private String format() {
        StringBuilder out = new StringBuilder();
        String currentSection = "";
        for (Entry<?> entry : entries) {
            if (!entry.section.equals(currentSection)) {
                if (!out.isEmpty()) out.append('\n');
                currentSection = entry.section;
                if (!currentSection.isEmpty()) {
                    out.append('[').append(currentSection).append("]\n");
                }
            }
            if (entry.comment != null && !entry.comment.isBlank()) {
                for (String line : entry.comment.split("\n")) {
                    out.append("# ").append(line).append('\n');
                }
            }
            out.append(entry.key).append(" = ").append(entry.formatValue()).append('\n');
        }
        return out.toString();
    }

    static Map<String, String> parse(String content) {
        Map<String, String> result = new LinkedHashMap<>();
        String section = "";
        String[] lines = content.replace("\r\n", "\n").replace('\r', '\n').split("\n");
        for (int i = 0; i < lines.length; i++) {
            String line = stripComment(lines[i]).trim();
            if (line.isEmpty()) continue;
            if (line.startsWith("[") && line.endsWith("]")) {
                section = line.substring(1, line.length() - 1).trim();
                continue;
            }
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            String key = line.substring(0, eq).trim();
            String value = line.substring(eq + 1).trim();
            if (value.startsWith("[") && !hasMatchingBracket(value)) {
                StringBuilder multi = new StringBuilder(value);
                while (i + 1 < lines.length && !hasMatchingBracket(multi.toString())) {
                    i++;
                    String next = stripComment(lines[i]).trim();
                    if (!next.isEmpty()) multi.append(' ').append(next);
                }
                value = multi.toString();
            }
            String fullKey = section.isEmpty() ? key : section + "." + key;
            result.put(fullKey, value);
        }
        return result;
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
