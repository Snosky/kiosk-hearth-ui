// SPDX-License-Identifier: Apache-2.0
package fr.snosky.hearthui;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Resolves fleet-synced plugin settings into per-device effective settings using
 * {@code device=value} override maps and the {@code {device}} placeholder.
 */
final class DeviceSettingsResolver {
    static final String KEY_VOICE_PALETTE = "voicePalette";
    static final String KEY_VOICE_PALETTE_OVERRIDES = "voicePaletteOverrides";
    static final String KEY_VOICE_MATCH_ENTITY = "voiceMatchEntity";
    static final String KEY_VOICE_MATCH_OVERRIDES = "voiceMatchOverrides";

    private static final String[] DEVICE_INFO_KEYS = new String[] {
        "deviceName", "kioskName", "name", "hostname", "deviceId", "id"
    };

    private DeviceSettingsResolver() {}

    /**
     * Returns a copy of {@code rawSettings} with per-device {@code voicePalette} and
     * {@code voiceMatchEntity} resolved against {@code deviceInfo}.
     */
    static Map<String, Object> resolveEffectiveSettings(Map<String, Object> rawSettings, Map<?, ?> deviceInfo) {
        Map<String, Object> out = rawSettings == null ? new HashMap<>() : new HashMap<>(rawSettings);
        Set<String> ids = extractIdentifiers(deviceInfo);
        String slug = extractPrimarySlug(deviceInfo);

        out.put(KEY_VOICE_PALETTE, resolveVoicePalette(rawSettings, ids));
        out.put(KEY_VOICE_MATCH_ENTITY, resolveVoiceMatchEntity(rawSettings, ids, slug));
        return out;
    }

    static String resolveVoicePalette(Map<String, Object> rawSettings, Set<String> deviceIds) {
        String base = normalizePaletteOrFallback(
            rawSettings == null ? null : rawSettings.get(KEY_VOICE_PALETTE),
            HearthPalette.OPT_WALNUT_HONEY
        );
        if (rawSettings == null || deviceIds.isEmpty()) return base;

        String matched = findOverride(parseOverrides(rawSettings.get(KEY_VOICE_PALETTE_OVERRIDES)), deviceIds);
        if (matched == null) return base;

        String normalized = HearthPalette.normalizeOption(matched);
        return normalized != null ? normalized : base;
    }

    static String resolveVoiceMatchEntity(
        Map<String, Object> rawSettings,
        Set<String> deviceIds,
        String deviceSlug
    ) {
        if (rawSettings == null) return "";
        if (!deviceIds.isEmpty()) {
            String matched = findOverride(parseOverrides(rawSettings.get(KEY_VOICE_MATCH_OVERRIDES)), deviceIds);
            if (matched != null) {
                if (isDisableToken(matched)) return "";
                return applyDevicePlaceholder(matched, deviceSlug);
            }
        }
        Object rawEntity = rawSettings.get(KEY_VOICE_MATCH_ENTITY);
        if (!(rawEntity instanceof String)) return "";
        return applyDevicePlaceholder(((String) rawEntity).trim(), deviceSlug);
    }

    static Set<String> extractIdentifiers(Map<?, ?> deviceInfo) {
        Set<String> out = new LinkedHashSet<>();
        if (deviceInfo == null) return out;
        for (String key : DEVICE_INFO_KEYS) {
            Object val = deviceInfo.get(key);
            if (!(val instanceof String)) continue;
            String trimmed = ((String) val).trim();
            if (trimmed.isEmpty()) continue;
            out.add(trimmed.toLowerCase(Locale.ROOT));
            String slug = slugify(trimmed);
            if (!slug.isEmpty()) out.add(slug);
        }
        return out;
    }

    static String extractPrimarySlug(Map<?, ?> deviceInfo) {
        if (deviceInfo == null) return "";
        for (String key : DEVICE_INFO_KEYS) {
            Object val = deviceInfo.get(key);
            if (!(val instanceof String)) continue;
            String slug = slugify((String) val);
            if (!slug.isEmpty()) return slug;
        }
        return "";
    }

    static Map<String, String> parseOverrides(Object raw) {
        Map<String, String> out = new LinkedHashMap<>();
        if (!(raw instanceof String)) return out;
        String text = (String) raw;
        if (text.trim().isEmpty()) return out;

        String[] entries = text.split("[,;\\r\\n]+");
        for (String entry : entries) {
            int eq = entry.indexOf('=');
            if (eq <= 0) continue;
            String key = entry.substring(0, eq).trim();
            String val = entry.substring(eq + 1).trim();
            if (key.isEmpty()) continue;
            out.put(key.toLowerCase(Locale.ROOT), val);
            String slugKey = slugify(key);
            if (!slugKey.isEmpty() && !out.containsKey(slugKey)) {
                out.put(slugKey, val);
            }
        }
        return out;
    }

    private static String findOverride(Map<String, String> overrides, Set<String> deviceIds) {
        if (overrides.isEmpty() || deviceIds.isEmpty()) return null;
        for (String id : deviceIds) {
            if (overrides.containsKey(id)) {
                return overrides.get(id);
            }
        }
        return null;
    }

    private static String applyDevicePlaceholder(String value, String deviceSlug) {
        if (value == null || value.isEmpty()) return "";
        String lower = value.toLowerCase(Locale.ROOT);
        int idx = lower.indexOf("{device}");
        if (idx < 0) return value;
        if (deviceSlug == null || deviceSlug.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(value.length());
        int start = 0;
        while (idx >= 0) {
            sb.append(value, start, idx).append(deviceSlug);
            start = idx + "{device}".length();
            idx = lower.indexOf("{device}", start);
        }
        sb.append(value, start, value.length());
        return sb.toString();
    }

    private static boolean isDisableToken(String value) {
        if (value == null || value.isEmpty()) return true;
        String lower = value.trim().toLowerCase(Locale.ROOT);
        return "none".equals(lower) || "off".equals(lower) || "-".equals(lower);
    }

    private static String normalizePaletteOrFallback(Object raw, String fallback) {
        if (raw instanceof String) {
            String normalized = HearthPalette.normalizeOption((String) raw);
            if (normalized != null) return normalized;
        }
        return fallback;
    }

    static String slugify(String input) {
        if (input == null) return "";
        String lower = input.trim().toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder(lower.length());
        boolean prevUnderscore = true;
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) {
                sb.append(c);
                prevUnderscore = false;
            } else if (!prevUnderscore) {
                sb.append('_');
                prevUnderscore = true;
            }
        }
        int len = sb.length();
        if (len > 0 && sb.charAt(len - 1) == '_') {
            sb.setLength(len - 1);
        }
        return sb.toString();
    }
}
