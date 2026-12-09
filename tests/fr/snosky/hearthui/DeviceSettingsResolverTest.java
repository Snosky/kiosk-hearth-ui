// SPDX-License-Identifier: Apache-2.0
package fr.snosky.hearthui;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/** Unit tests for fleet-sync per-device settings resolution. */
public final class DeviceSettingsResolverTest {
    public static void main(String[] args) {
        testPaletteOverrideByDeviceName();
        testPaletteOverrideAcceptsSlugsAndFollowKs();
        testVoiceMatchOverrideAndDisableToken();
        testVoiceMatchDevicePlaceholder();
        testVoiceMatchPlaceholderWaitsForDeviceInfo();
        testPreservesUnrelatedSettings();
        System.out.println("DeviceSettingsResolverTest: all assertions passed.");
    }

    private static void testPaletteOverrideByDeviceName() {
        Map<String, Object> raw = new HashMap<>();
        raw.put("voicePalette", "Walnut & Honey");
        raw.put("voicePaletteOverrides", "Salon=Nocturnal Plum\nChambre=Warm Stone");

        Map<String, Object> salonInfo = Collections.singletonMap("deviceName", "Salon");
        Map<String, Object> resolvedSalon = DeviceSettingsResolver.resolveEffectiveSettings(raw, salonInfo);
        assertEquals("Nocturnal Plum", resolvedSalon.get("voicePalette"), "Salon palette override");

        Map<String, Object> kitchenInfo = Collections.singletonMap("deviceName", "Kitchen");
        Map<String, Object> resolvedKitchen = DeviceSettingsResolver.resolveEffectiveSettings(raw, kitchenInfo);
        assertEquals("Walnut & Honey", resolvedKitchen.get("voicePalette"), "Fallback to base palette");
    }

    private static void testPaletteOverrideAcceptsSlugsAndFollowKs() {
        Map<String, Object> raw = new HashMap<>();
        raw.put("voicePalette", "Walnut & Honey");
        raw.put("voicePaletteOverrides", "echo_show_8=follow-ks, bureau=bronze-espresso");

        Map<String, Object> echoInfo = Collections.singletonMap("kioskName", "Echo Show 8");
        Map<String, Object> resolvedEcho = DeviceSettingsResolver.resolveEffectiveSettings(raw, echoInfo);
        assertEquals(HearthPalette.OPT_FOLLOW_KS, resolvedEcho.get("voicePalette"), "Slugified device + follow-ks");

        Map<String, Object> bureauInfo = Collections.singletonMap("name", "Bureau");
        Map<String, Object> resolvedBureau = DeviceSettingsResolver.resolveEffectiveSettings(raw, bureauInfo);
        assertEquals(HearthPalette.OPT_BRONZE_ESPRESSO, resolvedBureau.get("voicePalette"), "Bronze slug");
    }

    private static void testVoiceMatchOverrideAndDisableToken() {
        Map<String, Object> raw = new HashMap<>();
        raw.put("voiceMatchEntity", "sensor.default_speaker");
        raw.put("voiceMatchOverrides", "Salon=sensor.salon_speaker, Kitchen=none, Hallway=");

        Map<String, Object> salonInfo = Collections.singletonMap("deviceName", "Salon");
        assertEquals(
            "sensor.salon_speaker",
            DeviceSettingsResolver.resolveEffectiveSettings(raw, salonInfo).get("voiceMatchEntity"),
            "Salon voice match override"
        );

        Map<String, Object> kitchenInfo = Collections.singletonMap("deviceName", "Kitchen");
        assertEquals(
            "",
            DeviceSettingsResolver.resolveEffectiveSettings(raw, kitchenInfo).get("voiceMatchEntity"),
            "Kitchen disabled via none"
        );

        Map<String, Object> hallwayInfo = Collections.singletonMap("deviceName", "Hallway");
        assertEquals(
            "",
            DeviceSettingsResolver.resolveEffectiveSettings(raw, hallwayInfo).get("voiceMatchEntity"),
            "Hallway disabled via empty value"
        );

        Map<String, Object> bedroomInfo = Collections.singletonMap("deviceName", "Bedroom");
        assertEquals(
            "sensor.default_speaker",
            DeviceSettingsResolver.resolveEffectiveSettings(raw, bedroomInfo).get("voiceMatchEntity"),
            "Bedroom falls back to base voiceMatchEntity"
        );
    }

    private static void testVoiceMatchDevicePlaceholder() {
        Map<String, Object> raw = new HashMap<>();
        raw.put("voiceMatchEntity", "sensor.{device}_speaker");

        Map<String, Object> info = Collections.singletonMap("deviceName", "Echo Show 8");
        assertEquals(
            "sensor.echo_show_8_speaker",
            DeviceSettingsResolver.resolveEffectiveSettings(raw, info).get("voiceMatchEntity"),
            "{device} placeholder replaced with primary slug"
        );
    }

    private static void testVoiceMatchPlaceholderWaitsForDeviceInfo() {
        Map<String, Object> raw = new HashMap<>();
        raw.put("voiceMatchEntity", "sensor.{device}_speaker");

        assertEquals(
            "",
            DeviceSettingsResolver.resolveEffectiveSettings(raw, Collections.emptyMap()).get("voiceMatchEntity"),
            "{device} should resolve to empty until deviceInfo arrives"
        );
    }

    private static void testPreservesUnrelatedSettings() {
        Map<String, Object> raw = new HashMap<>();
        raw.put("voiceShowTools", Boolean.FALSE);
        raw.put("agendaExtraCalendars", "calendar.family");

        Map<String, Object> resolved = DeviceSettingsResolver.resolveEffectiveSettings(raw, Collections.emptyMap());
        assertEquals(Boolean.FALSE, resolved.get("voiceShowTools"), "voiceShowTools preserved");
        assertEquals("calendar.family", resolved.get("agendaExtraCalendars"), "agendaExtraCalendars preserved");
    }

    private static void assertEquals(Object expected, Object actual, String label) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(label + ": expected <" + expected + "> but was <" + actual + ">");
        }
    }
}
