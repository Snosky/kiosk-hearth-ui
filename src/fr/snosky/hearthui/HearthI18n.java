// SPDX-License-Identifier: Apache-2.0
package fr.snosky.hearthui;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import me.jxl.kiosk.plugins.PluginHost;
import org.json.JSONObject;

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

    private static void mergeFromHostAsset(PluginHost host, String relativePath, Map<String, String> target) {
        try {
            String assetPath = host.assetPath(relativePath);
            if (assetPath == null || assetPath.isEmpty()) return;
            File file = new File(assetPath);
            if (!file.isFile()) return;
            String content = readUtf8(file);
            if (content.isEmpty()) return;
            flattenJson("", new JSONObject(content), target);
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

    private static void flattenJson(String prefix, JSONObject obj, Map<String, String> out) {
        Iterator<String> keys = obj.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            String fullKey = prefix.isEmpty() ? key : (prefix + "." + key);
            Object val = obj.opt(key);
            if (val instanceof JSONObject) {
                flattenJson(fullKey, (JSONObject) val, out);
            } else if (val instanceof String) {
                String text = (String) val;
                if (!text.isEmpty()) {
                    out.put(fullKey, text);
                }
            }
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
