// SPDX-License-Identifier: Apache-2.0
package fr.snosky.hearthui;

import java.util.HashMap;
import java.util.Map;

/** Pure-JVM unit tests for {@link QrCodePayload} and {@link QrCodeEncoder}. */
public final class QrCodeTest {
    public static void main(String[] args) {
        testTextPayload();
        testWifiPayload();
        testVCardPayload();
        testImageModeReturnsEmpty();
        testParseColor();
        testEncoderStructureAndVersions();
        testEncoderRejectsInvalidInputs();
        System.out.println("QrCodeTest passed.");
    }

    private static void testTextPayload() {
        Map<String, Object> args = new HashMap<>();
        args.put("mode", "text");
        args.put("content", "https://example.com");
        assertEq("https://example.com", QrCodePayload.fromArgs(args), "text url");

        // Entity state overrides static content when valid
        args.put("entity_state", "https://ha.local/share/123");
        assertEq("https://ha.local/share/123", QrCodePayload.fromArgs(args), "entity state override");

        // Unknown/unavailable entity state falls back to static content
        args.put("entity_state", "unavailable");
        assertEq("https://example.com", QrCodePayload.fromArgs(args), "unavailable fallback");
        args.put("entity_state", "unknown");
        assertEq("https://example.com", QrCodePayload.fromArgs(args), "unknown fallback");

        // Wi-Fi shorthand in content field
        args.clear();
        args.put("content", "wifi:GuestNet;Secret123;WPA;hidden");
        assertEq("WIFI:T:WPA;S:GuestNet;P:Secret123;H:true;;", QrCodePayload.fromArgs(args), "wifi shorthand");

        // Raw WIFI: string passes through unchanged
        args.put("content", "WIFI:T:WPA;S:Home;P:Pass;;");
        assertEq("WIFI:T:WPA;S:Home;P:Pass;;", QrCodePayload.fromArgs(args), "wifi raw passthrough");
    }

    private static void testWifiPayload() {
        Map<String, Object> args = new HashMap<>();
        args.put("mode", "wifi");
        args.put("wifi_ssid", "Home;Net:2.4");
        args.put("wifi_password", "p@ss,w\\ord\"1");
        args.put("wifi_security", "WPA");
        args.put("wifi_hidden", Boolean.TRUE);
        assertEq(
            "WIFI:T:WPA;S:Home\\;Net\\:2.4;P:p@ss\\,w\\\\ord\\\"1;H:true;;",
            QrCodePayload.fromArgs(args),
            "wifi escaped hidden"
        );

        // Open network omits password
        args.put("wifi_security", "nopass");
        args.put("wifi_hidden", Boolean.FALSE);
        assertEq(
            "WIFI:T:nopass;S:Home\\;Net\\:2.4;;",
            QrCodePayload.fromArgs(args),
            "wifi nopass"
        );

        // Missing SSID returns empty
        args.put("wifi_ssid", "   ");
        assertEq("", QrCodePayload.fromArgs(args), "wifi empty ssid");
    }

    private static void testVCardPayload() {
        Map<String, Object> args = new HashMap<>();
        args.put("mode", "vcard");
        args.put("contact_name", "Jean Dupont");
        args.put("contact_phone", "+33600000000");
        args.put("contact_email", "jean@example.com");
        args.put("contact_org", "Maison;Nord");
        args.put("contact_url", "https://example.com");
        args.put("contact_note", "Line 1\nLine 2");

        String vcard = QrCodePayload.fromArgs(args);
        assertTrue(vcard.startsWith("BEGIN:VCARD\nVERSION:3.0\n"), "vcard header");
        assertTrue(vcard.contains("FN:Jean Dupont\n"), "vcard fn");
        assertTrue(vcard.contains("N:Dupont;Jean;;;\n"), "vcard n");
        assertTrue(vcard.contains("ORG:Maison\\;Nord\n"), "vcard org escaped");
        assertTrue(vcard.contains("TEL:+33600000000\n"), "vcard tel");
        assertTrue(vcard.contains("EMAIL:jean@example.com\n"), "vcard email");
        assertTrue(vcard.contains("URL:https://example.com\n"), "vcard url");
        assertTrue(vcard.contains("NOTE:Line 1\\nLine 2\n"), "vcard note escaped");
        assertTrue(vcard.endsWith("END:VCARD"), "vcard footer");

        // All empty returns empty
        assertEq("", QrCodePayload.buildVCard("", "", "", "", "", ""), "vcard empty");
    }

    private static void testImageModeReturnsEmpty() {
        Map<String, Object> args = new HashMap<>();
        args.put("mode", "image");
        args.put("content", "https://example.com");
        assertEq("", QrCodePayload.fromArgs(args), "image mode ignored");
    }

    private static void testParseColor() {
        // Kiosk Satellite sends CSS #RRGGBBAA (alpha last), not Android #AARRGGBB
        assertEq(0xFFD49B6A, QrCodePayload.parseColor("#d49b6aff", 0xFF111111), "css RRGGBBAA bronze");
        assertEq(0x80D49B6A, QrCodePayload.parseColor("#d49b6a80", 0xFF111111), "css RRGGBBAA semi-transparent");
        assertEq(0xFFD49B6A, QrCodePayload.parseColor("#d49b6a", 0xFF111111), "css RRGGBB bronze");
        assertEq(0xFFAABBCC, QrCodePayload.parseColor("#abc", 0xFF111111), "css RGB shorthand");
        assertEq(0xFFD49B6A, QrCodePayload.parseColor(Integer.valueOf(0xFFD49B6A), 0xFF111111), "packed int");
        assertEq(0xFF111111, QrCodePayload.parseColor("invalid", 0xFF111111), "fallback on invalid");
    }

    private static void testEncoderStructureAndVersions() {
        // Short URL -> Version 1 (21x21)
        QrCodeEncoder.QrMatrix v1 = QrCodeEncoder.encode("HELLO");
        assertEq(1, v1.version, "v1 version");
        assertEq(21, v1.size, "v1 size");
        verifyInvariants(v1);

        // Typical URL -> Version 2 or 3
        QrCodeEncoder.QrMatrix url = QrCodeEncoder.encode("https://example.com/kiosk");
        assertTrue(url.version >= 2 && url.version <= 4, "url version range: " + url.version);
        assertEq(url.version * 4 + 17, url.size, "url size formula");
        verifyInvariants(url);

        // Wi-Fi string with UTF-8 accents
        String wifi = QrCodePayload.buildWifi("Réseau Invité", "MotDePasse€123!", "WPA", false);
        QrCodeEncoder.QrMatrix wifiQr = QrCodeEncoder.encode(wifi);
        verifyInvariants(wifiQr);

        // Full vCard -> Version >= 5
        String vcard = QrCodePayload.buildVCard(
            "Marie Curie",
            "+33102030405",
            "marie@example.com",
            "Laboratoire",
            "https://example.com",
            "Contact invité"
        );
        QrCodeEncoder.QrMatrix vcardQr = QrCodeEncoder.encode(vcard);
        assertTrue(vcardQr.version >= 5, "vcard version >= 5");
        verifyInvariants(vcardQr);

        // Version 7+ (triggers version information bits)
        StringBuilder longText = new StringBuilder();
        for (int i = 0; i < 160; i++) longText.append('A');
        QrCodeEncoder.QrMatrix v7Plus = QrCodeEncoder.encode(longText.toString());
        assertTrue(v7Plus.version >= 7, "v7+ version: " + v7Plus.version);
        verifyInvariants(v7Plus);

        // Exact max capacity succeeds
        int maxLen = QrCodeEncoder.maxByteLength();
        assertEq(362, maxLen, "max byte length v14 ECC M");
        StringBuilder maxText = new StringBuilder(maxLen);
        for (int i = 0; i < maxLen; i++) maxText.append('x');
        QrCodeEncoder.QrMatrix maxQr = QrCodeEncoder.encode(maxText.toString());
        assertEq(14, maxQr.version, "max payload uses v14");
        verifyInvariants(maxQr);
    }

    private static void verifyInvariants(QrCodeEncoder.QrMatrix m) {
        int s = m.size;
        // All three 7x7 finder corners must be dark at outer border and center 3x3, light on ring 1
        verifyFinder(m, 0, 0);
        verifyFinder(m, s - 7, 0);
        verifyFinder(m, 0, s - 7);

        // Timing patterns along row 6 and column 6
        for (int i = 8; i < s - 8; i++) {
            boolean expected = (i % 2 == 0);
            assertTrue(m.isDark(i, 6) == expected, "horiz timing at x=" + i + " v=" + m.version);
            assertTrue(m.isDark(6, i) == expected, "vert timing at y=" + i + " v=" + m.version);
        }

        // Fixed dark module at (8, size - 8)
        assertTrue(m.isDark(8, s - 8), "dark module at v=" + m.version);

        // Mask is in [0..7]
        assertTrue(m.mask >= 0 && m.mask <= 7, "valid mask");
    }

    private static void verifyFinder(QrCodeEncoder.QrMatrix m, int ox, int oy) {
        for (int dy = 0; dy < 7; dy++) {
            for (int dx = 0; dx < 7; dx++) {
                int dist = Math.max(Math.abs(dx - 3), Math.abs(dy - 3));
                boolean expectedDark = dist != 2;
                assertTrue(
                    m.isDark(ox + dx, oy + dy) == expectedDark,
                    "finder at (" + ox + "," + oy + ") offset (" + dx + "," + dy + ")"
                );
            }
        }
    }

    private static void testEncoderRejectsInvalidInputs() {
        try {
            QrCodeEncoder.encode("");
            throw new AssertionError("Expected IllegalArgumentException for empty string");
        } catch (IllegalArgumentException expected) {
            // OK
        }
        StringBuilder tooLong = new StringBuilder(QrCodeEncoder.maxByteLength() + 1);
        for (int i = 0; i <= QrCodeEncoder.maxByteLength(); i++) tooLong.append('z');
        try {
            QrCodeEncoder.encode(tooLong.toString());
            throw new AssertionError("Expected IllegalArgumentException for oversized payload");
        } catch (IllegalArgumentException expected) {
            // OK
        }
    }

    private static void assertEq(Object expected, Object actual, String msg) {
        if (!String.valueOf(expected).equals(String.valueOf(actual))) {
            throw new AssertionError(msg + ": expected=[" + expected + "] actual=[" + actual + "]");
        }
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) {
            throw new AssertionError("Assertion failed: " + msg);
        }
    }
}
