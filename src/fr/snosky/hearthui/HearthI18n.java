// SPDX-License-Identifier: Apache-2.0
package fr.snosky.hearthui;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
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
    public static final String OPT_AUTO = "Auto";
    public static final String OPT_ENGLISH = "English";
    public static final String OPT_FRENCH = "Fran\u00e7ais";

    private static final String[] HOST_LANGUAGE_KEYS = new String[] {
        "uiLanguage", "appLanguage", "language", "locale"
    };

    private final String language;
    private final Locale locale;
    private final Map<String, String> strings;

    private HearthI18n(String language, Locale locale, Map<String, String> strings) {
        this.language = language;
        this.locale = locale;
        this.strings = Collections.unmodifiableMap(strings);
    }

    /** Loads translations for the current device locale (falling back to English). */
    public static HearthI18n load(PluginHost host) {
        Locale deviceLocale = defaultDisplayLocale();
        String lang = normalizeLanguageCode(deviceLocale.getLanguage());
        if (lang.isEmpty()) lang = "en";
        return loadForLocale(host, lang, localeForLanguage(lang, deviceLocale));
    }

    /** Loads translations for {@code lang} (e.g. "en", "fr", "fr-FR", "Français"), falling back to "en". */
    public static HearthI18n loadForLanguage(PluginHost host, String lang) {
        String cleanLang = normalizeLanguageCode(lang);
        if (cleanLang.isEmpty()) cleanLang = "en";
        return loadForLocale(host, cleanLang, localeForLanguage(cleanLang, null));
    }

    /** Loads translations for {@code lang} while keeping {@code locale} for date/time formatting. */
    public static HearthI18n loadForLocale(PluginHost host, String lang, Locale locale) {
        String cleanLang = normalizeLanguageCode(lang);
        if (cleanLang.isEmpty()) cleanLang = "en";
        Locale effectiveLocale = locale != null ? locale : localeForLanguage(cleanLang, null);

        Map<String, String> merged = defaultEnglishStrings();
        if (host != null) {
            boolean loadedEn = mergeFromHostAsset(host, "i18n/en.json", merged);
            if (!loadedEn) {
                safeLog(host, "HearthI18n: failed to load assets/i18n/en.json");
            }
            if (!"en".equals(cleanLang)) {
                mergeFromHostAsset(host, "i18n/" + cleanLang + ".json", merged);
            }
        }
        return new HearthI18n(cleanLang, effectiveLocale, merged);
    }

    /**
     * Resolves the effective ISO-639-1 language code using priority:
     * explicit plugin setting &gt; Kiosk Satellite host language &gt; non-English device locale
     * &gt; Home Assistant language &gt; device locale / {@code "en"}.
     */
    public static String resolveLanguage(
        String settingOption,
        Map<?, ?> deviceInfo,
        String haLanguage,
        Locale deviceLocale
    ) {
        String explicit = normalizeLanguageCode(settingOption);
        if (!explicit.isEmpty()) {
            return explicit;
        }

        String hostLang = extractHostLanguage(deviceInfo);
        if (!hostLang.isEmpty()) {
            return hostLang;
        }

        Locale dev = deviceLocale != null ? deviceLocale : defaultDisplayLocale();
        String deviceLang = dev == null ? "" : normalizeLanguageCode(dev.getLanguage());
        if (!deviceLang.isEmpty() && !"en".equals(deviceLang)) {
            return deviceLang;
        }

        String haLang = normalizeLanguageCode(haLanguage);
        if (!haLang.isEmpty()) {
            return haLang;
        }

        return !deviceLang.isEmpty() ? deviceLang : "en";
    }

    /** Returns a {@link Locale} matching {@code lang}, preserving regional info from {@code deviceLocale} when compatible. */
    public static Locale localeForLanguage(String lang, Locale deviceLocale) {
        String cleanLang = normalizeLanguageCode(lang);
        if (cleanLang.isEmpty()) cleanLang = "en";
        if (deviceLocale != null) {
            String devLang = normalizeLanguageCode(deviceLocale.getLanguage());
            if (cleanLang.equals(devLang)) {
                return deviceLocale;
            }
        }
        if ("fr".equals(cleanLang)) return Locale.FRENCH;
        if ("en".equals(cleanLang)) return Locale.ENGLISH;
        Locale resolved = Locale.forLanguageTag(cleanLang);
        return (resolved != null && !resolved.getLanguage().isEmpty()) ? resolved : Locale.ENGLISH;
    }

    /** Returns the device's display locale (API 24+ {@code Locale.Category.DISPLAY} with fallback). */
    public static Locale defaultDisplayLocale() {
        try {
            Locale display = Locale.getDefault(Locale.Category.DISPLAY);
            if (display != null && !display.getLanguage().isEmpty()) {
                return display;
            }
        } catch (Throwable ignored) {}
        Locale def = Locale.getDefault();
        return def != null ? def : Locale.ENGLISH;
    }

    /** Extracts a normalized language code from Kiosk Satellite {@code deviceInfo} / {@code ks.host.info}, or {@code ""}. */
    public static String extractHostLanguage(Map<?, ?> deviceInfo) {
        if (deviceInfo == null || deviceInfo.isEmpty()) return "";
        for (String key : HOST_LANGUAGE_KEYS) {
            Object val = deviceInfo.get(key);
            if (val instanceof String) {
                String code = normalizeLanguageCode((String) val);
                if (!code.isEmpty()) return code;
            }
        }
        return "";
    }

    /**
     * Normalizes a setting label or locale tag ({@code "Français"}, {@code "fr-FR"}, {@code "fr_CA"},
     * {@code "English"}, {@code "en_US"}, {@code "Auto"}) into a lowercase ISO language code or {@code ""}.
     */
    public static String normalizeLanguageCode(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return "";
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if ("auto".equals(lower) || "default".equals(lower) || "system".equals(lower)) {
            return "";
        }
        if ("french".equals(lower) || "fran\u00e7ais".equals(lower) || "francais".equals(lower)) {
            return "fr";
        }
        if ("english".equals(lower) || "anglais".equals(lower)) {
            return "en";
        }
        int sep = -1;
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if (c == '-' || c == '_' || c == ' ' || c == '(') {
                sep = i;
                break;
            }
        }
        String primary = sep > 0 ? lower.substring(0, sep) : lower;
        if (primary.length() < 2 || primary.length() > 3) {
            return "";
        }
        for (int i = 0; i < primary.length(); i++) {
            char c = primary.charAt(i);
            if (c < 'a' || c > 'z') return "";
        }
        return primary;
    }

    /** Returns the resolved lowercase ISO language code (e.g. {@code "en"}, {@code "fr"}). */
    public String language() {
        return language;
    }

    /** Returns the {@link Locale} matching the resolved language (for date/time formatting). */
    public Locale locale() {
        return locale;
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

    private static boolean mergeFromHostAsset(PluginHost host, String relativePath, Map<String, String> target) {
        String content = readHostAsset(host, relativePath);
        if (content.isEmpty()) return false;
        try {
            JsonParser.flatten(content, target);
            return true;
        } catch (Throwable error) {
            safeLog(host, "HearthI18n: failed to parse " + relativePath + ": " + error.getMessage());
            return false;
        }
    }

    private static String readHostAsset(PluginHost host, String relativePath) {
        try (InputStream stream = host.openAsset(relativePath)) {
            if (stream != null) {
                String content = readUtf8(stream);
                if (!content.isEmpty()) return content;
            }
        } catch (Throwable ignored) {}

        try {
            String assetPath = host.assetPath(relativePath);
            if (assetPath == null || assetPath.isEmpty()) return "";
            File file = new File(assetPath);
            if (!file.isFile()) return "";
            try (InputStream stream = new FileInputStream(file)) {
                return readUtf8(stream);
            }
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String readUtf8(InputStream stream) {
        StringBuilder sb = new StringBuilder();
        char[] buf = new char[1024];
        try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            int read;
            while ((read = reader.read(buf)) >= 0) {
                sb.append(buf, 0, read);
            }
        } catch (Throwable ignored) {
            return "";
        }
        return sb.toString();
    }

    private static void safeLog(PluginHost host, String message) {
        if (host == null || message == null) return;
        try {
            host.log(message);
        } catch (Throwable ignored) {}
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
