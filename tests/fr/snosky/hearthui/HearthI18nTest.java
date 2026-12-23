// SPDX-License-Identifier: Apache-2.0
package fr.snosky.hearthui;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import me.jxl.kiosk.plugins.PluginHost;

/** Unit tests for Hearth UI language resolution and localization loading. */
public final class HearthI18nTest {
    private static final class AssetHost implements PluginHost {
        final boolean enableOpenAsset;
        final boolean enableAssetPath;

        AssetHost(boolean enableOpenAsset, boolean enableAssetPath) {
            this.enableOpenAsset = enableOpenAsset;
            this.enableAssetPath = enableAssetPath;
        }

        @Override
        public InputStream openAsset(String name) throws IOException {
            if (!enableOpenAsset) {
                throw new UnsupportedOperationException("openAsset disabled");
            }
            Path p = Paths.get("assets", name);
            if (!p.toFile().isFile()) {
                throw new IllegalArgumentException("Missing asset: " + name);
            }
            return new FileInputStream(p.toFile());
        }

        @Override
        public String assetPath(String name) {
            if (!enableAssetPath) {
                throw new UnsupportedOperationException("assetPath disabled");
            }
            Path p = Paths.get("assets", name);
            return p.toFile().isFile() ? p.toAbsolutePath().toString() : null;
        }

        @Override
        public void showWindow(String title, String message, String buttonLabel) {}

        @Override
        public void hideWindow() {}

        @Override
        public void log(String message) {}
    }

    public static void main(String[] args) {
        testNormalizeLanguageCode();
        testResolveLanguagePriority();
        testLocaleForLanguage();
        testLoadViaOpenAssetAndAssetPathFallback();
        testFrenchCardDataMap();
        System.out.println("HearthI18nTest: all assertions passed.");
    }

    private static void testNormalizeLanguageCode() {
        assertEquals("", HearthI18n.normalizeLanguageCode(null), "null");
        assertEquals("", HearthI18n.normalizeLanguageCode(""), "empty");
        assertEquals("", HearthI18n.normalizeLanguageCode("Auto"), "Auto");
        assertEquals("", HearthI18n.normalizeLanguageCode("default"), "default");
        assertEquals("fr", HearthI18n.normalizeLanguageCode("fr"), "fr");
        assertEquals("fr", HearthI18n.normalizeLanguageCode("fr-FR"), "fr-FR");
        assertEquals("fr", HearthI18n.normalizeLanguageCode("fr_CA"), "fr_CA");
        assertEquals("fr", HearthI18n.normalizeLanguageCode("Fran\u00e7ais"), "Français");
        assertEquals("fr", HearthI18n.normalizeLanguageCode("French"), "French");
        assertEquals("en", HearthI18n.normalizeLanguageCode("en-US"), "en-US");
        assertEquals("en", HearthI18n.normalizeLanguageCode("English"), "English");
        assertEquals("de", HearthI18n.normalizeLanguageCode("de_DE"), "de_DE");
    }

    private static void testResolveLanguagePriority() {
        Map<String, Object> emptyDevice = Collections.emptyMap();
        Map<String, Object> frHostInfo = Collections.<String, Object>singletonMap("uiLanguage", "fr-FR");

        // 1. Explicit setting always wins over everything else
        assertEquals(
            "fr",
            HearthI18n.resolveLanguage("Fran\u00e7ais", emptyDevice, "en", Locale.US),
            "Explicit French overrides English Android and English HA"
        );
        assertEquals(
            "en",
            HearthI18n.resolveLanguage("English", frHostInfo, "fr", Locale.FRANCE),
            "Explicit English overrides French host, HA, and Android"
        );

        // 2. Auto + Kiosk Satellite host language takes precedence
        assertEquals(
            "fr",
            HearthI18n.resolveLanguage("Auto", frHostInfo, "en", Locale.US),
            "Auto uses KS host uiLanguage when present"
        );

        // 3. Auto + Android English + Home Assistant French -> adopts HA French!
        assertEquals(
            "fr",
            HearthI18n.resolveLanguage("Auto", emptyDevice, "fr", Locale.US),
            "Auto falls back to HA language when Android OS is English"
        );

        // 4. Auto + Android French + Home Assistant English -> respects Android French
        assertEquals(
            "fr",
            HearthI18n.resolveLanguage("Auto", emptyDevice, "en", Locale.FRANCE),
            "Auto respects non-English Android OS locale"
        );

        // 5. Auto + English everywhere -> en
        assertEquals(
            "en",
            HearthI18n.resolveLanguage("Auto", emptyDevice, "en", Locale.US),
            "Auto defaults to English when both OS and HA are English"
        );
    }

    private static void testLocaleForLanguage() {
        assertEquals(Locale.CANADA_FRENCH, HearthI18n.localeForLanguage("fr", Locale.CANADA_FRENCH), "Preserves compatible regional locale");
        assertEquals("fr", HearthI18n.localeForLanguage("fr", Locale.US).getLanguage(), "Switches Locale to French when device is US English");
        assertEquals("en", HearthI18n.localeForLanguage("en", Locale.FRANCE).getLanguage(), "Switches Locale to English when device is French");
    }

    private static void testLoadViaOpenAssetAndAssetPathFallback() {
        AssetHost openOnly = new AssetHost(true, false);
        HearthI18n frOpen = HearthI18n.loadForLanguage(openOnly, "fr-FR");
        assertEquals("fr", frOpen.language(), "openAsset language");
        assertEquals("Chauffer", frOpen.get("cards.climate_mode_heat", ""), "openAsset French climate_mode_heat");

        AssetHost pathOnly = new AssetHost(false, true);
        HearthI18n frPath = HearthI18n.loadForLanguage(pathOnly, "Fran\u00e7ais");
        assertEquals("fr", frPath.language(), "assetPath fallback language");
        assertEquals("Ensoleill\u00e9", frPath.get("cards.weather_sunny", ""), "assetPath French weather_sunny");

        // Unsupported language falls back cleanly to English asset strings
        HearthI18n deFallback = HearthI18n.loadForLanguage(openOnly, "de-DE");
        assertEquals("de", deFallback.language(), "keeps resolved language tag");
        assertEquals("Heat", deFallback.get("cards.climate_mode_heat", ""), "falls back to en.json strings");
    }

    private static void testFrenchCardDataMap() {
        AssetHost host = new AssetHost(true, true);
        HearthI18n fr = HearthI18n.loadForLanguage(host, "fr");
        Map<String, Object> cardData = fr.cardDataMap();
        assertEquals("Chauffer", cardData.get("climate_mode_heat"), "cardData climate_mode_heat");
        assertEquals("Stop", cardData.get("climate_mode_off"), "cardData climate_mode_off");
        assertEquals("En chauffe", cardData.get("climate_status_heating"), "cardData climate_status_heating");
        assertEquals("CONSIGNE", cardData.get("climate_target_label"), "cardData climate_target_label");
        assertEquals("Ensoleill\u00e9", cardData.get("weather_sunny"), "cardData weather_sunny");
        assertEquals("D\u00e9sarm\u00e9e", cardData.get("alarm_state_disarmed"), "cardData alarm_state_disarmed");
        assertEquals("Alarme Maison", cardData.get("alarm_title_default"), "cardData alarm_title_default");
        assertEquals("Aujourd\u2019hui", cardData.get("agenda_today_title"), "cardData agenda_today_title");
    }

    private static void assertEquals(Object expected, Object actual, String label) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(label + ": expected <" + expected + "> but was <" + actual + ">");
        }
    }
}
