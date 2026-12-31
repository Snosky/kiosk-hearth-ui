// SPDX-License-Identifier: Apache-2.0
package fr.snosky.hearthui;

import fr.snosky.hearthui.voice.BronzeEspressoVoicePlugin;
import fr.snosky.hearthui.voice.NocturnalPlumVoicePlugin;
import fr.snosky.hearthui.voice.WalnutHoneyVoicePlugin;
import fr.snosky.hearthui.voice.WarmStoneVoicePlugin;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import me.jxl.kiosk.plugins.OverlayFactory;
import me.jxl.kiosk.plugins.OverlaySpec;
import me.jxl.kiosk.plugins.PluginHost;

/** Unit and integration tests for the Hearth UI Voice Skin (SDK 1 voice.skin + voice.text + voice.match). */
public final class VoiceSkinControllerTest {

    private static final class VoiceHost implements PluginHost {
        final Set<String> subscriptions = new HashSet<>();
        final Map<String, CommandCallback> commands = new HashMap<>();
        final Map<String, CommandCallback> haCalls = new HashMap<>();
        final Map<String, OverlaySpec> overlays = new HashMap<>();
        final Map<String, Map<String, Object>> cardData = new HashMap<>();
        boolean rejectVoiceEvents;

        @Override
        public String assetPath(String relativePath) {
            Path p = Paths.get("assets", relativePath);
            return p.toFile().isFile() ? p.toAbsolutePath().toString() : null;
        }

        @Override
        public void subscribe(String event) {
            if (rejectVoiceEvents && event.startsWith("voice.")) {
                throw new IllegalArgumentException("Unknown KS event: " + event);
            }
            subscriptions.add(event);
        }

        @Override
        public void unsubscribe(String event) {
            subscriptions.remove(event);
        }

        @Override
        public void executeCommand(String command, Map<String, Object> arguments, CommandCallback callback) {
            commands.put(command, callback);
        }

        @Override
        public void haCall(Map<String, Object> message, CommandCallback callback) {
            Object type = message != null ? message.get("type") : null;
            if (type instanceof String && callback != null) {
                haCalls.put((String) type, callback);
            }
        }

        @Override
        public void showOverlay(String key, OverlaySpec spec, OverlayFactory factory) {
            assert key.matches("[a-z][a-z0-9_]{0,39}") : key;
            assert spec != null && factory != null;
            overlays.put(key, spec);
        }

        @Override
        public void hideOverlay(String key) {
            overlays.remove(key);
        }

        @Override
        public void publishCardData(String key, Map<String, Object> data) {
            cardData.put(key, new HashMap<>(data));
        }

        @Override
        public void publishSelect(String key, String name, String[] options, String state) {}

        @Override
        public void publishSwitch(String key, String name, boolean state) {}

        @Override
        public void publishTextSensor(String key, String name, String state) {}

        @Override
        public void publishBinarySensor(String key, String name, String deviceClass, Boolean state) {}

        @Override
        public void publishStatusTile(String key, String title, String level, String text) {}

        @Override
        public void status(String message, boolean error) {}

        @Override
        public void showWindow(String title, String message, String buttonLabel) {}

        @Override
        public void hideWindow() {}

        @Override
        public void log(String message) {}
    }

    private static Map<String, Object> map(Object... pairs) {
        Map<String, Object> out = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            out.put((String) pairs[i], pairs[i + 1]);
        }
        return out;
    }

    public static void main(String[] args) {
        testLazySubscriptionAndOverlayModes();
        testAppearanceTextAndVoiceMatch();
        testRaceSafetyAndOlderHost();
        testHearthPalettesAndPluginIntegration();
        testDistanceLegibilityTypography();
        testI18nStateLabels();
        testPluginLanguageResolutionAndLiveSwitching();
        testVoiceMatchPictureOpaqueFastPathAndCompanion();
        System.out.println("VoiceSkinControllerTest passed.");
    }

    private static void testLazySubscriptionAndOverlayModes() {
        VoiceHost host = new VoiceHost();
        VoiceSkinController ctrl = new VoiceSkinController();
        Map<String, Object> settings = map("voiceShowTools", true);

        ctrl.start(host, settings, false);

        // Before selection: ONLY voice.skin subscription + getVoiceState read (zero overhead)
        assert host.subscriptions.equals(Collections.singleton("voice.skin")) : host.subscriptions;
        assert host.commands.keySet().equals(Collections.singleton("getVoiceState")) : host.commands.keySet();

        // Not selected -> must ignore overlay events
        host.commands.get("getVoiceState").onResult(
            true,
            map("enabled", true, "state", "idle", "skinSelected", false, "overlay", "hidden"),
            null
        );
        ctrl.onEvent("ks.voice.overlay", map("overlay", "docked"));
        assert host.overlays.isEmpty() && ctrl.drawnMode() == null;

        // Selected -> subscribes to turn events (including native voice.match), never ha.entity.*, draws docked overlay
        ctrl.onEvent("ks.voice.skin", map("selected", true));
        assert host.subscriptions.containsAll(Arrays.asList(VoiceSkinController.TURN_EVENTS));
        for (String sub : host.subscriptions) {
            assert !sub.startsWith("ha.entity.") : "Unexpected HA entity subscription: " + sub;
        }
        assert host.commands.containsKey("getVoiceAppearance");
        assert host.commands.containsKey("getVoiceText");
        assert host.commands.containsKey("getVoiceMatch");

        OverlaySpec docked = host.overlays.get(VoiceSkinController.OVERLAY_KEY);
        assert docked != null && docked.onTop() && !docked.touchable();
        assert "docked".equals(ctrl.drawnMode());

        // Switch mid-turn to full screen
        ctrl.onEvent("ks.voice.overlay", map("overlay", "full"));
        OverlaySpec full = host.overlays.get(VoiceSkinController.OVERLAY_KEY);
        assert full != null && full != docked && full.onTop() && !full.touchable();
        assert "full".equals(ctrl.drawnMode());

        // Hide when turn ends
        ctrl.onEvent("ks.voice.overlay", map("overlay", "hidden"));
        assert !host.overlays.containsKey(VoiceSkinController.OVERLAY_KEY);
        assert ctrl.drawnMode() == null;

        // Deselect mid-turn -> hides overlay and releases all turn subscriptions
        ctrl.onEvent("ks.voice.overlay", map("overlay", "docked"));
        assert "docked".equals(ctrl.drawnMode());
        ctrl.onEvent("ks.voice.skin", map("selected", false));
        assert host.overlays.isEmpty() && ctrl.drawnMode() == null;
        assert host.subscriptions.equals(Collections.singleton("voice.skin")) : host.subscriptions;

        ctrl.stop();
    }

    private static void testAppearanceTextAndVoiceMatch() {
        VoiceHost host = new VoiceHost();
        VoiceSkinController ctrl = new VoiceSkinController();
        Map<String, Object> settings = map("voiceShowTools", true);

        ctrl.start(host, settings, true);
        ctrl.onEvent("ks.voice.skin", map("selected", true));
        ctrl.onEvent("ks.voice.overlay", map("overlay", "docked"));
        ctrl.onEvent("ks.voice.state", map("state", "listening"));
        ctrl.onEvent("ks.voice.level", map("level", 0.65));
        ctrl.onEvent("ks.voice.appearance", map("theme", "dark", "background", 0.5, "textScale", 1.25, "reactive", true));
        ctrl.onEvent("ks.voice.text", map(
            "command", "Play music in the living room",
            "answer", "Starting your mix in the living room.",
            "tools", Arrays.asList("media_player.play_media"),
            "streaming", true,
            "announcement", false
        ));

        ctrl.onEvent("ks.voice.match", map("enabled", true, "show", true, "state", "matching", "speaker", "Alex"));
        VoiceSkinState st = ctrl.snapshotState();
        assert "listening".equals(st.voiceState);
        assert "Play music in the living room".equals(st.command);
        assert "Starting your mix in the living room.".equals(st.answer);
        assert "media_player.play_media".equals(st.latestTool);
        assert st.streaming && !st.announcement;
        assert "Alex".equals(st.speakerName);
        assert HearthPalette.OPT_FOLLOW_KS.equals(st.paletteOption);
        assert "dark".equals(st.appearanceTheme);
        assert Float.valueOf(0.5f).equals(st.backdropOpacity);
        assert Float.compare(1.25f, st.textScale) == 0;
        assert st.reactive;

        // Kiosk "Show who is talking" disabled hides speaker badge
        ctrl.onEvent("ks.voice.match", map("enabled", true, "show", false, "state", "matching", "speaker", "Alex"));
        assert "".equals(ctrl.snapshotState().speakerName);

        // Disabled Voice Match or unknown speaker clears badge
        ctrl.onEvent("ks.voice.match", map("enabled", false, "show", true, "state", "none", "speaker", "Alex"));
        assert "".equals(ctrl.snapshotState().speakerName);
        ctrl.onEvent("ks.voice.match", map("enabled", true, "show", true, "state", "none", "speaker", "unknown"));
        assert "".equals(ctrl.snapshotState().speakerName);

        // Initial getVoiceMatch response populates speaker
        host.commands.get("getVoiceMatch").onResult(
            true,
            map("enabled", true, "show", true, "state", "matching", "speaker", "Jordan"),
            null
        );
        assert "Jordan".equals(ctrl.snapshotState().speakerName);
        assert ctrl.snapshotState().speakerColor == 0;

        // Kiosk Satellite SDK 1 speaker object payload (name + color)
        ctrl.onEvent("ks.voice.match", map(
            "enabled", true,
            "show", true,
            "state", "recognized",
            "speaker", map(
                "id", "sp_1",
                "name", "Sam",
                "personName", "Samantha",
                "color", "#4A90E2",
                "score", 0.94,
                "by", "voice"
            )
        ));
        assert "Sam".equals(ctrl.snapshotState().speakerName);
        assert ctrl.snapshotState().speakerColor == 0xFF4A90E2 : Integer.toHexString(ctrl.snapshotState().speakerColor);

        // Falls back to personName when name is missing
        ctrl.onEvent("ks.voice.match", map(
            "enabled", true,
            "show", true,
            "state", "recognized",
            "speaker", map("personName", "Taylor", "color", "not-a-color")
        ));
        assert "Taylor".equals(ctrl.snapshotState().speakerName);
        assert ctrl.snapshotState().speakerColor == 0;

        // Null speaker clears name and color
        ctrl.onEvent("ks.voice.match", map("enabled", true, "show", true, "state", "unknown", "speaker", null));
        assert "".equals(ctrl.snapshotState().speakerName);
        assert ctrl.snapshotState().speakerColor == 0;

        // getVoiceMatch with speaker object payload
        host.commands.get("getVoiceMatch").onResult(
            true,
            map("enabled", true, "show", true, "state", "recognized", "speaker", map("name", "Morgan", "color", "#80D49B6A")),
            null
        );
        assert "Morgan".equals(ctrl.snapshotState().speakerName);
        assert ctrl.snapshotState().speakerColor == 0x80D49B6A;

        ctrl.stop();
    }

    private static void testRaceSafetyAndOlderHost() {
        VoiceHost lateHost = new VoiceHost();
        VoiceSkinController ctrl = new VoiceSkinController();
        ctrl.start(lateHost, Collections.emptyMap(), false);
        ctrl.onEvent("ks.voice.skin", map("selected", true));
        ctrl.onEvent("ks.voice.overlay", map("overlay", "docked"));
        lateHost.commands.get("getVoiceState").onResult(
            true,
            map("skinSelected", false, "overlay", "hidden"),
            null
        );
        assert "docked".equals(ctrl.drawnMode());
        assert lateHost.overlays.containsKey(VoiceSkinController.OVERLAY_KEY);
        ctrl.stop();

        VoiceHost olderHost = new VoiceHost();
        olderHost.rejectVoiceEvents = true;
        VoiceSkinController olderCtrl = new VoiceSkinController();
        olderCtrl.start(olderHost, Collections.emptyMap(), false);
        assert olderHost.commands.isEmpty();
        olderCtrl.stop();
    }

    private static void testHearthPalettesAndPluginIntegration() {
        for (String opt : HearthPalette.PALETTE_OPTIONS) {
            if (HearthPalette.OPT_FOLLOW_KS.equals(opt)) continue;
            HearthPalette dark = HearthPalette.resolve(opt, true, null);
            HearthPalette light = HearthPalette.resolve(opt, false, null);
            assert dark.backdrop != light.backdrop;
            assert dark.accent != 0 && light.accent != 0;
        }
        assert HearthPalette.KEY_NOCTURNAL_PLUM.equals(HearthPalette.normalizeKey("Prune Nocturne"));
        assert HearthPalette.KEY_WARM_STONE.equals(HearthPalette.normalizeKey("warm-stone"));
        assert HearthPalette.speakerAccent("Alex", true) == HearthPalette.speakerAccent("  alex ", true);

        // End-to-end through each themed Voice Skin companion plugin
        VoiceSkinPluginBase[] variants = new VoiceSkinPluginBase[] {
            new WalnutHoneyVoicePlugin(),
            new NocturnalPlumVoicePlugin(),
            new BronzeEspressoVoicePlugin(),
            new WarmStoneVoicePlugin()
        };
        String[] expectedPalettes = new String[] {
            HearthPalette.OPT_WALNUT_HONEY,
            HearthPalette.OPT_NOCTURNAL_PLUM,
            HearthPalette.OPT_BRONZE_ESPRESSO,
            HearthPalette.OPT_WARM_STONE
        };
        for (int i = 0; i < variants.length; i++) {
            VoiceHost host = new VoiceHost();
            VoiceSkinPluginBase plugin = variants[i];
            plugin.start(host, Collections.emptyMap());
            plugin.onEvent("ks.voice.skin", map("selected", true));
            plugin.onEvent("ks.voice.overlay", map("overlay", "docked"));
            assert "docked".equals(plugin.voiceSkinDrawnMode());
            assert expectedPalettes[i].equals(plugin.currentVoiceSkinState().paletteOption)
                : expectedPalettes[i] + " vs " + plugin.currentVoiceSkinState().paletteOption;
            plugin.stop();
            assert host.overlays.isEmpty();
        }
    }

    private static void testDistanceLegibilityTypography() {
        assert Float.compare(VoiceSkinView.MIN_TEXT_SCALE, VoiceSkinView.clampTextScale(0.2f)) == 0;
        assert Float.compare(VoiceSkinView.MAX_TEXT_SCALE, VoiceSkinView.clampTextScale(3.5f)) == 0;
        assert Float.compare(1.0f, VoiceSkinView.clampTextScale(Float.NaN)) == 0;

        assert VoiceSkinView.answerSp(true, true, 1.0f) >= 28f;
        assert VoiceSkinView.commandSp(true, true, 1.0f) >= 22f;
        assert VoiceSkinView.stateLabelSp(false, 1.0f) >= 18f;
        assert VoiceSkinView.answerSp(false, false, 1.25f) > VoiceSkinView.answerSp(false, false, 1.0f);
    }

    private static void testI18nStateLabels() {
        VoiceHost host = new VoiceHost();
        HearthI18n en = HearthI18n.loadForLanguage(host, "en");
        HearthI18n fr = HearthI18n.loadForLanguage(host, "fr");

        VoiceSkinState listening = new VoiceSkinState(
            "listening", "", "", "", false, false, "", "auto", null, 1.0f, true, HearthPalette.OPT_WALNUT_HONEY, true
        );
        assert "Listening\u2026".equals(VoiceSkinView.formatStateLabel(listening, en));
        assert "\u00c9coute\u2026".equals(VoiceSkinView.formatStateLabel(listening, fr));
    }

    private static void testPluginLanguageResolutionAndLiveSwitching() {
        Locale prevDefault = Locale.getDefault();
        try {
            Locale.setDefault(Locale.US);
            VoiceHost host = new VoiceHost();
            HearthUiPlugin plugin = new HearthUiPlugin();

            // Start in Auto mode on an English OS: initial publish is English
            plugin.start(host, map("language", HearthI18n.OPT_AUTO));
            assert "en".equals(plugin.activeLanguage()) : plugin.activeLanguage();
            assert "Heat".equals(host.cardData.get("i18n").get("climate_mode_heat"));
            assert host.haCalls.containsKey("get_config");

            // Home Assistant reports language="fr" -> plugin republishes French i18n & French clock date!
            host.haCalls.get("get_config").onResult(true, map("language", "fr", "country", "FR"), null);
            assert "fr".equals(plugin.activeLanguage()) : plugin.activeLanguage();
            assert "Chauffer".equals(host.cardData.get("i18n").get("climate_mode_heat"));
            assert "Ensoleill\u00e9".equals(host.cardData.get("i18n").get("weather_sunny"));
            assert "D\u00e9sarm\u00e9e".equals(host.cardData.get("i18n").get("alarm_state_disarmed"));
            assert "Aujourd\u2019hui".equals(host.cardData.get("i18n").get("agenda_today_title"));
            String frClockDate = String.valueOf(host.cardData.get("clock").get("dateFull"));
            String enClockDate = String.valueOf(HearthUiPlugin.buildClockCardData(System.currentTimeMillis(), Locale.US).get("dateFull"));
            assert !frClockDate.equals(enClockDate) : "Clock date should switch to French: " + frClockDate;

            // Explicit override via configure() switches live to English and back to French
            plugin.configure(map("language", HearthI18n.OPT_ENGLISH));
            assert "en".equals(plugin.activeLanguage()) : plugin.activeLanguage();
            assert "Heat".equals(host.cardData.get("i18n").get("climate_mode_heat"));

            plugin.configure(map("language", HearthI18n.OPT_FRENCH));
            assert "fr".equals(plugin.activeLanguage()) : plugin.activeLanguage();
            assert "Chauffer".equals(host.cardData.get("i18n").get("climate_mode_heat"));

            plugin.stop();
        } finally {
            Locale.setDefault(prevDefault);
        }
    }

    private static void testVoiceMatchPictureOpaqueFastPathAndCompanion() {
        VoiceHost host = new VoiceHost();
        VoiceSkinController ctrl = new VoiceSkinController(HearthPalette.OPT_WALNUT_HONEY);
        ctrl.start(host, Collections.emptyMap(), false);

        // Companion screen state + assistant slot 2
        host.commands.get("getVoiceState").onResult(
            true,
            map("enabled", false, "companion", true, "assistant", 2, "state", "listening", "skinSelected", true, "overlay", "full"),
            null
        );
        VoiceSkinState st = ctrl.snapshotState();
        assert st.companionScreen;
        assert st.assistantSlot == 2;
        assert "full".equals(ctrl.drawnMode());
        OverlaySpec initialFull = host.overlays.get(VoiceSkinController.OVERLAY_KEY);
        assert initialFull != null && !initialFull.opaque();

        // Background 100% triggers opaque(true) fast path on full overlay with NONE enter swap
        ctrl.onEvent("ks.voice.appearance", map("theme", "dark", "background", 1.0, "textScale", 1.0, "reactive", true));
        OverlaySpec opaqueFull = host.overlays.get(VoiceSkinController.OVERLAY_KEY);
        assert opaqueFull != null && opaqueFull != initialFull && opaqueFull.opaque();
        assert OverlaySpec.NONE.equals(opaqueFull.enter());

        // Dropping background below 100% disables opaque(true)
        ctrl.onEvent("ks.voice.appearance", map("theme", "dark", "background", 0.85, "textScale", 1.0, "reactive", true));
        OverlaySpec translucentFull = host.overlays.get(VoiceSkinController.OVERLAY_KEY);
        assert translucentFull != null && translucentFull != opaqueFull && !translucentFull.opaque();

        // Voice Match with show=false and showPicture=true shows avatar only and triggers getSpeakerPicture
        host.commands.remove("getSpeakerPicture");
        ctrl.onEvent("ks.voice.match", map(
            "enabled", true,
            "show", false,
            "showPicture", true,
            "state", "recognized",
            "speaker", map("id", "sp_42", "name", "Alex", "color", "#dca255", "picture", true)
        ));
        VoiceSkinState picOnly = ctrl.snapshotState();
        assert "Alex".equals(picOnly.speakerName);
        assert !picOnly.showSpeakerName;
        assert picOnly.showSpeakerPicture;
        assert host.commands.containsKey("getSpeakerPicture");

        // Both show=true and showPicture=false keeps name pill without picture
        ctrl.onEvent("ks.voice.match", map(
            "enabled", true,
            "show", true,
            "showPicture", false,
            "state", "recognized",
            "speaker", map("id", "sp_42", "name", "Alex", "color", "#dca255", "picture", true)
        ));
        VoiceSkinState nameOnly = ctrl.snapshotState();
        assert nameOnly.showSpeakerName && !nameOnly.showSpeakerPicture;

        ctrl.stop();
    }
}
