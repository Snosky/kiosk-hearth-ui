// SPDX-License-Identifier: Apache-2.0
package fr.snosky.hearthui;

import java.util.Locale;
import java.util.Map;

/**
 * Formats QR code payloads from native dashboard card {@code args}.
 *
 * <p>Supported modes:
 * <ul>
 *   <li>{@code text} — raw text, URL, {@code mailto:}, {@code tel:}, or Home Assistant entity state</li>
 *   <li>{@code wifi} — standard {@code WIFI:T:...;S:...;P:...;;} network access string</li>
 *   <li>{@code vcard} — vCard 3.0 contact card</li>
 *   <li>{@code image} — handled declaratively by the card template ({@code image} block)</li>
 * </ul>
 */
public final class QrCodePayload {
    public static final String MODE_IMAGE = "image";
    public static final String MODE_TEXT = "text";
    public static final String MODE_WIFI = "wifi";
    public static final String MODE_VCARD = "vcard";

    private QrCodePayload() {}

    /**
     * Resolves the QR string to encode from the texture block {@code args}.
     * Returns an empty string when mode is {@code image} or required fields are missing.
     */
    public static String fromArgs(Map<String, Object> args) {
        if (args == null || args.isEmpty()) return "";
        String mode = normalizeMode(str(args, "mode"));
        if (MODE_IMAGE.equals(mode)) {
            return "";
        }
        if (MODE_WIFI.equals(mode)) {
            return buildWifi(
                str(args, "wifi_ssid"),
                str(args, "wifi_password"),
                str(args, "wifi_security"),
                bool(args, "wifi_hidden", false)
            );
        }
        if (MODE_VCARD.equals(mode)) {
            return buildVCard(
                str(args, "contact_name"),
                str(args, "contact_phone"),
                str(args, "contact_email"),
                str(args, "contact_org"),
                str(args, "contact_url"),
                str(args, "contact_note")
            );
        }
        // Default: text / URL mode (entity state takes precedence if provided and non-empty).
        String entityState = str(args, "entity_state");
        if (!entityState.isEmpty() && !"unknown".equalsIgnoreCase(entityState) && !"unavailable".equalsIgnoreCase(entityState)) {
            return normalizeContentShortcut(entityState);
        }
        return normalizeContentShortcut(str(args, "content"));
    }

    /**
     * Expands convenient shorthand strings in {@code content} (e.g. {@code wifi:SSID;password[;WPA|WEP|nopass][;hidden]})
     * while passing standard URLs, text, {@code WIFI:...}, and {@code BEGIN:VCARD...} through unchanged.
     */
    static String normalizeContentShortcut(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        if (raw.regionMatches(true, 0, "wifi:", 0, 5) && !raw.startsWith("WIFI:T:")) {
            String rest = raw.substring(5);
            String[] parts = rest.split(";", -1);
            String ssid = parts.length > 0 ? parts[0] : "";
            String pass = parts.length > 1 ? parts[1] : "";
            String sec = parts.length > 2 && !parts[2].trim().isEmpty() ? parts[2] : (pass.isEmpty() ? "nopass" : "WPA");
            boolean hidden = parts.length > 3 && "hidden".equalsIgnoreCase(parts[3].trim());
            return buildWifi(ssid, pass, sec, hidden);
        }
        return raw;
    }

    public static String normalizeMode(String raw) {
        if (raw == null) return MODE_TEXT;
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        if (MODE_WIFI.equals(lower) || "wi-fi".equals(lower)) return MODE_WIFI;
        if (MODE_VCARD.equals(lower) || "contact".equals(lower)) return MODE_VCARD;
        if (MODE_IMAGE.equals(lower) || "url_image".equals(lower)) return MODE_IMAGE;
        return MODE_TEXT;
    }

    /** Builds a standard Wi-Fi QR payload: {@code WIFI:T:<auth>;S:<ssid>;P:<pass>;H:true;;}. */
    public static String buildWifi(String ssid, String password, String security, boolean hidden) {
        String cleanSsid = ssid == null ? "" : ssid.trim();
        if (cleanSsid.isEmpty()) return "";

        String auth = normalizeWifiSecurity(security);
        String pass = password == null ? "" : password;

        StringBuilder sb = new StringBuilder(64);
        sb.append("WIFI:T:").append(auth).append(';');
        sb.append("S:").append(escapeWifi(cleanSsid)).append(';');
        if (!"nopass".equals(auth) && !pass.isEmpty()) {
            sb.append("P:").append(escapeWifi(pass)).append(';');
        }
        if (hidden) {
            sb.append("H:true;");
        }
        sb.append(';');
        return sb.toString();
    }

    /** Builds a vCard 3.0 payload for scanning contacts on iOS and Android. */
    public static String buildVCard(
        String fullName,
        String phone,
        String email,
        String org,
        String url,
        String note
    ) {
        String fn = fullName == null ? "" : fullName.trim();
        String tel = phone == null ? "" : phone.trim();
        String mail = email == null ? "" : email.trim();
        String company = org == null ? "" : org.trim();
        String web = url == null ? "" : url.trim();
        String memo = note == null ? "" : note.trim();

        if (fn.isEmpty() && tel.isEmpty() && mail.isEmpty() && company.isEmpty() && web.isEmpty() && memo.isEmpty()) {
            return "";
        }

        StringBuilder sb = new StringBuilder(128);
        sb.append("BEGIN:VCARD\nVERSION:3.0\n");
        if (!fn.isEmpty()) {
            sb.append("FN:").append(escapeVCard(fn)).append('\n');
            int lastSpace = fn.lastIndexOf(' ');
            if (lastSpace > 0 && lastSpace < fn.length() - 1) {
                String given = fn.substring(0, lastSpace).trim();
                String family = fn.substring(lastSpace + 1).trim();
                sb.append("N:").append(escapeVCard(family)).append(';').append(escapeVCard(given)).append(";;;\n");
            } else {
                sb.append("N:").append(escapeVCard(fn)).append(";;;;\n");
            }
        }
        if (!company.isEmpty()) {
            sb.append("ORG:").append(escapeVCard(company)).append('\n');
        }
        if (!tel.isEmpty()) {
            sb.append("TEL:").append(escapeVCard(tel)).append('\n');
        }
        if (!mail.isEmpty()) {
            sb.append("EMAIL:").append(escapeVCard(mail)).append('\n');
        }
        if (!web.isEmpty()) {
            sb.append("URL:").append(web).append('\n');
        }
        if (!memo.isEmpty()) {
            sb.append("NOTE:").append(escapeVCard(memo)).append('\n');
        }
        sb.append("END:VCARD");
        return sb.toString();
    }

    static String normalizeWifiSecurity(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "WPA";
        String upper = raw.trim().toUpperCase(Locale.ROOT);
        if ("WEP".equals(upper)) return "WEP";
        if ("NONE".equals(upper) || "NOPASS".equals(upper) || "OPEN".equals(upper)) return "nopass";
        return "WPA";
    }

    static String escapeWifi(String input) {
        StringBuilder sb = new StringBuilder(input.length() + 4);
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c == '\\' || c == ';' || c == ',' || c == ':' || c == '"') {
                sb.append('\\');
            }
            sb.append(c);
        }
        return sb.toString();
    }

    static String escapeVCard(String input) {
        StringBuilder sb = new StringBuilder(input.length() + 4);
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c == '\r') continue;
            if (c == '\n') {
                sb.append("\\n");
            } else if (c == '\\' || c == ';' || c == ',') {
                sb.append('\\').append(c);
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    static String str(Map<String, Object> args, String key) {
        Object val = args.get(key);
        if (val == null) return "";
        String s = String.valueOf(val).trim();
        return "null".equalsIgnoreCase(s) ? "" : s;
    }

    static boolean bool(Map<String, Object> args, String key, boolean fallback) {
        Object val = args.get(key);
        if (val instanceof Boolean) return ((Boolean) val).booleanValue();
        if (val instanceof String) {
            String s = ((String) val).trim().toLowerCase(Locale.ROOT);
            if ("true".equals(s) || "1".equals(s) || "yes".equals(s)) return true;
            if ("false".equals(s) || "0".equals(s) || "no".equals(s)) return false;
        }
        if (val instanceof Number) return ((Number) val).intValue() != 0;
        return fallback;
    }

    /**
     * Parses a packed ARGB integer/long or CSS hex string ({@code #RGB}, {@code #RRGGBB}, {@code #RRGGBBAA})
     * into an Android packed ARGB color int ({@code 0xAARRGGBB}).
     *
     * <p>Kiosk Satellite serializes color tokens in CSS {@code #RRGGBBAA} order (alpha last).
     */
    public static int parseColor(Object raw, int fallback) {
        if (raw == null) return fallback;
        if (raw instanceof Number) {
            return ((Number) raw).intValue();
        }
        String s = String.valueOf(raw).trim();
        if (s.isEmpty() || "null".equalsIgnoreCase(s)) return fallback;
        if (s.charAt(0) == '#') {
            String hex = s.substring(1);
            try {
                if (hex.length() == 3) {
                    int r = Integer.parseInt(hex.substring(0, 1), 16) * 17;
                    int g = Integer.parseInt(hex.substring(1, 2), 16) * 17;
                    int b = Integer.parseInt(hex.substring(2, 3), 16) * 17;
                    return (0xFF << 24) | (r << 16) | (g << 8) | b;
                }
                if (hex.length() == 6) {
                    int rgb = Integer.parseInt(hex, 16);
                    return (0xFF << 24) | rgb;
                }
                if (hex.length() == 8) {
                    // CSS #RRGGBBAA -> Android 0xAARRGGBB
                    int r = Integer.parseInt(hex.substring(0, 2), 16);
                    int g = Integer.parseInt(hex.substring(2, 4), 16);
                    int b = Integer.parseInt(hex.substring(4, 6), 16);
                    int a = Integer.parseInt(hex.substring(6, 8), 16);
                    return (a << 24) | (r << 16) | (g << 8) | b;
                }
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }
}
