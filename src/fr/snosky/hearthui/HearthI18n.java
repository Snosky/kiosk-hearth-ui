// SPDX-License-Identifier: Apache-2.0
package fr.snosky.hearthui;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import me.jxl.kiosk.plugins.PluginHost;

/**
 * Lightweight offline-first localization helper backed by {@code assets/i18n/<lang>.json},
 * falling back to {@code en.json} and built-in English defaults.
 */
public final class HearthI18n {
    private final Map<String, String> strings;

    private HearthI18n(Map<String, String> strings) {
        this.strings = Collections.unmodifiableMap(strings);
    }

    /** Loads translations for the current device locale (falling back to English). */
    public static HearthI18n load(PluginHost host) {
        String lang = Locale.getDefault().getLanguage();
        return loadForLanguage(host, lang);
    }

    /** Loads translations for {@code lang} (e.g. "en", "fr"), falling back to "en" and defaults. */
    public static HearthI18n loadForLanguage(PluginHost host, String lang) {
        Map<String, String> merged = defaultEnglishStrings();
        if (host != null) {
            mergeFromHostAsset(host, "i18n/en.json", merged);
            String cleanLang = lang == null ? "" : lang.trim().toLowerCase(Locale.ROOT);
            if (!cleanLang.isEmpty() && !"en".equals(cleanLang)) {
                mergeFromHostAsset(host, "i18n/" + cleanLang + ".json", merged);
            }
        }
        return new HearthI18n(merged);
    }

    /** Returns the localized string for {@code key}, or {@code fallback} if missing. */
    public String get(String key, String fallback) {
        String value = strings.get(key);
        return (value != null && !value.isEmpty()) ? value : fallback;
    }

    /** Returns a flat map of {@code cards.<key>} entries (without prefix) for {@code data.i18n.*}. */
    public Map<String, Object> cardDataMap() {
        Map<String, Object> out = new HashMap<>();
        for (Map.Entry<String, String> entry : strings.entrySet()) {
            String k = entry.getKey();
            if (k != null && k.startsWith("cards.")) {
                out.put(k.substring("cards.".length()), entry.getValue());
            }
        }
        return out;
    }

    private static void mergeFromHostAsset(PluginHost host, String relativePath, Map<String, String> target) {
        try {
            String assetPath = host.assetPath(relativePath);
            if (assetPath == null || assetPath.isEmpty()) return;
            File file = new File(assetPath);
            if (!file.isFile()) return;
            String content = readUtf8(file);
            if (content.isEmpty()) return;
            JsonParser.flatten(content, target);
        } catch (Throwable ignored) {}
    }

    private static String readUtf8(File file) {
        StringBuilder sb = new StringBuilder();
        char[] buf = new char[1024];
        try (InputStreamReader reader = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)) {
            int read;
            while ((read = reader.read(buf)) >= 0) {
                sb.append(buf, 0, read);
            }
        } catch (Throwable ignored) {
            return "";
        }
        return sb.toString();
    }

    /** Minimal zero-dependency JSON object flattener (avoids Android stub org.json in JVM tests). */
    private static final class JsonParser {
        private final String src;
        private int pos;

        private JsonParser(String src) {
            this.src = src;
        }

        static void flatten(String json, Map<String, String> out) {
            JsonParser p = new JsonParser(json);
            p.skipWs();
            if (p.peek() == '{') {
                p.parseObject("", out);
            }
        }

        private void parseObject(String prefix, Map<String, String> out) {
            pos++; // '{'
            skipWs();
            if (peek() == '}') {
                pos++;
                return;
            }
            while (pos < src.length()) {
                skipWs();
                if (peek() != '"') break;
                String key = parseString();
                String fullKey = prefix.isEmpty() ? key : (prefix + "." + key);
                skipWs();
                if (peek() != ':') break;
                pos++;
                skipWs();
                char ch = peek();
                if (ch == '{') {
                    parseObject(fullKey, out);
                } else if (ch == '"') {
                    String val = parseString();
                    if (!val.isEmpty()) {
                        out.put(fullKey, val);
                    }
                } else {
                    skipValue();
                }
                skipWs();
                if (peek() == ',') {
                    pos++;
                } else if (peek() == '}') {
                    pos++;
                    return;
                } else {
                    return;
                }
            }
        }

        private String parseString() {
            pos++; // '"'
            StringBuilder sb = new StringBuilder();
            while (pos < src.length()) {
                char c = src.charAt(pos++);
                if (c == '"') return sb.toString();
                if (c == '\\' && pos < src.length()) {
                    char esc = src.charAt(pos++);
                    switch (esc) {
                        case '"': case '\\': case '/': sb.append(esc); break;
                        case 'b': sb.append('\b'); break;
                        case 'f': sb.append('\f'); break;
                        case 'n': sb.append('\n'); break;
                        case 'r': sb.append('\r'); break;
                        case 't': sb.append('\t'); break;
                        case 'u':
                            if (pos + 4 <= src.length()) {
                                sb.append((char) Integer.parseInt(src.substring(pos, pos + 4), 16));
                                pos += 4;
                            }
                            break;
                        default: sb.append(esc); break;
                    }
                } else {
                    sb.append(c);
                }
            }
            return sb.toString();
        }

        private void skipValue() {
            char ch = peek();
            if (ch == '"') {
                parseString();
            } else if (ch == '{') {
                pos++;
                skipWs();
                while (pos < src.length() && peek() != '}') {
                    skipValue();
                    skipWs();
                    if (peek() == ':' || peek() == ',') pos++;
                    skipWs();
                }
                if (peek() == '}') pos++;
            } else if (ch == '[') {
                pos++;
                skipWs();
                while (pos < src.length() && peek() != ']') {
                    skipValue();
                    skipWs();
                    if (peek() == ',') pos++;
                    skipWs();
                }
                if (peek() == ']') pos++;
            } else {
                while (pos < src.length()) {
                    char c = src.charAt(pos);
                    if (c == ',' || c == '}' || c == ']' || Character.isWhitespace(c)) break;
                    pos++;
                }
            }
        }

        private void skipWs() {
            while (pos < src.length() && Character.isWhitespace(src.charAt(pos))) {
                pos++;
            }
        }

        private char peek() {
            return pos < src.length() ? src.charAt(pos) : '\0';
        }
    }

    private static Map<String, String> defaultEnglishStrings() {
        Map<String, String> defaults = new HashMap<>();
        defaults.put("voice_skin.brand", "Hearth UI");
        defaults.put("voice_skin.state_listening", "Listening\u2026");
        defaults.put("voice_skin.state_processing", "Thinking\u2026");
        defaults.put("voice_skin.state_responding", "Responding");
        defaults.put("voice_skin.state_error", "Error");
        defaults.put("voice_skin.state_announcement", "Announcement");
        defaults.put("voice_skin.quote_open", "\u201c");
        defaults.put("voice_skin.quote_close", "\u201d");
        return defaults;
    }
}
