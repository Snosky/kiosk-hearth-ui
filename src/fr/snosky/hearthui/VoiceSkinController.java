// SPDX-License-Identifier: Apache-2.0
package fr.snosky.hearthui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.util.Base64;
import android.view.View;
import java.io.File;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import me.jxl.kiosk.plugins.KsTheme;
import me.jxl.kiosk.plugins.OverlayFactory;
import me.jxl.kiosk.plugins.OverlaySpec;
import me.jxl.kiosk.plugins.PluginHost;

/**
 * Controls the Hearth UI Voice Skin ({@code voice.skin} + {@code voice.text} + {@code voice.match}).
 *
 * <p>Zero-overhead when not picked: subscribes only to {@code voice.skin} until the user selects
 * Hearth UI for Assistant 1 or Assistant 2. Once selected, follows turn overlay, state (including
 * companion screens and assistant slot), level, conversation text, appearance settings (including
 * {@link OverlaySpec#opaque(boolean)} fast path at 100% backdrop), and native Voice Match speaker
 * name + profile picture.
 */
final class VoiceSkinController {
    static final String OVERLAY_KEY = "voice_skin";
    static final String[] TURN_EVENTS = {
        "voice.overlay",
        "voice.state",
        "voice.level",
        "voice.text",
        "voice.appearance",
        "voice.match"
    };

    private PluginHost host;
    private HearthI18n i18n = HearthI18n.load(null);
    private int generation;
    private boolean selected;
    private boolean skinHeard;
    private boolean following;
    private boolean appearanceHeard;
    private boolean compactDevice;

    private String overlayMode = "hidden";
    private String drawnMode;
    private boolean drawnFullOpaque;
    private String voiceState = "idle";
    private int assistantSlot;
    private boolean companionScreen;
    private volatile float level;
    private String command = "";
    private String answer = "";
    private String latestTool = "";
    private boolean streaming;
    private boolean announcement;

    private String appearanceTheme = "auto";
    private Float backdropOpacity;
    private float textScale = 1.0f;
    private boolean reactive = true;

    private final String paletteOption;
    private String speakerName = "";
    private String speakerId = "";
    private int speakerColor;
    private boolean showSpeakerName;
    private boolean showSpeakerPicture;
    private boolean speakerHasPicture;
    private final Map<String, Bitmap> speakerPictureCache = new HashMap<>();
    private String speakerPictureInFlightKey = "";
    private boolean showTools = true;

    VoiceSkinController() {
        this(HearthPalette.OPT_FOLLOW_KS);
    }

    VoiceSkinController(String paletteOption) {
        this.paletteOption = (paletteOption != null && HearthPalette.isValidOption(paletteOption))
            ? HearthPalette.normalizeOption(paletteOption)
            : HearthPalette.OPT_WALNUT_HONEY;
    }

    private Typeface cachedTypeface;
    private boolean typefaceAttempted;
    private volatile VoiceSkinView activeView;

    synchronized void start(PluginHost host, Map<String, Object> settings, boolean compactDevice) {
        start(host, settings, compactDevice, HearthI18n.load(host));
    }

    synchronized void start(PluginHost host, Map<String, Object> settings, boolean compactDevice, HearthI18n i18n) {
        this.host = host;
        this.i18n = i18n != null ? i18n : HearthI18n.load(host);
        this.compactDevice = compactDevice;
        this.selected = false;
        this.skinHeard = false;
        this.following = false;
        this.appearanceHeard = false;
        this.overlayMode = "hidden";
        this.drawnMode = null;
        this.drawnFullOpaque = false;
        this.voiceState = "idle";
        this.assistantSlot = 0;
        this.companionScreen = false;
        this.level = 0f;
        this.command = "";
        this.answer = "";
        this.latestTool = "";
        this.streaming = false;
        this.announcement = false;
        this.appearanceTheme = "auto";
        this.backdropOpacity = null;
        this.textScale = 1.0f;
        this.reactive = true;
        clearSpeakerState();
        this.speakerPictureCache.clear();
        this.speakerPictureInFlightKey = "";
        this.activeView = null;
        this.cachedTypeface = null;
        this.typefaceAttempted = false;

        applySettings(settings);

        int currentGen = ++generation;
        try {
            host.subscribe("voice.skin");
        } catch (IllegalArgumentException | UnsupportedOperationException | IllegalStateException olderHost) {
            return;
        }

        try {
            host.executeCommand("getVoiceState", Collections.<String, Object>emptyMap(), (ok, data, error) -> {
                synchronized (VoiceSkinController.this) {
                    if (currentGen != generation || host == null || !ok || !(data instanceof Map)) return;
                    Map<?, ?> stateMap = (Map<?, ?>) data;
                    if (!skinHeard) {
                        selected = Boolean.TRUE.equals(stateMap.get("skinSelected"));
                    }
                    if ("hidden".equals(overlayMode) && stateMap.get("overlay") instanceof String) {
                        overlayMode = (String) stateMap.get("overlay");
                    }
                    if ("idle".equals(voiceState) && stateMap.get("state") instanceof String) {
                        voiceState = (String) stateMap.get("state");
                    }
                    applyVoiceStateMeta(stateMap);
                    syncTurnSubscriptions();
                    syncOverlay(false);
                }
            });
        } catch (UnsupportedOperationException | IllegalStateException ignored) {}
    }

    synchronized void configure(Map<String, Object> settings) {
        configure(settings, this.i18n);
    }

    synchronized void configure(Map<String, Object> settings, HearthI18n nextI18n) {
        if (host == null) return;
        if (nextI18n != null) {
            this.i18n = nextI18n;
        }
        applySettings(settings);
        pushI18nAndStateToView();
    }

    synchronized void setI18n(HearthI18n nextI18n) {
        if (nextI18n == null) return;
        this.i18n = nextI18n;
        pushI18nAndStateToView();
    }

    synchronized void setCompactDevice(boolean compact) {
        if (this.compactDevice == compact) return;
        this.compactDevice = compact;
        pushStateToView();
    }

    synchronized boolean onEvent(String event, Map<String, Object> payload) {
        if (host == null || event == null) return false;
        Map<String, Object> data = payload == null ? Collections.emptyMap() : payload;

        if ("ks.voice.skin".equals(event)) {
            selected = Boolean.TRUE.equals(data.get("selected"));
            skinHeard = true;
            syncTurnSubscriptions();
            syncOverlay(false);
            return true;
        }
        if ("ks.voice.overlay".equals(event)) {
            overlayMode = data.get("overlay") instanceof String ? (String) data.get("overlay") : "hidden";
            if ("hidden".equals(overlayMode)) {
                level = 0f;
            }
            syncOverlay(false);
            return true;
        }
        if ("ks.voice.state".equals(event)) {
            voiceState = data.get("state") instanceof String ? (String) data.get("state") : "idle";
            applyVoiceStateMeta(data);
            if ("listening".equals(voiceState)) {
                streaming = false;
            }
            pushStateToView();
            return true;
        }
        if ("ks.voice.level".equals(event)) {
            Object raw = data.get("level");
            float v = raw instanceof Number ? ((Number) raw).floatValue() : 0f;
            level = Math.max(0f, Math.min(1f, v));
            VoiceSkinView view = activeView;
            if (view != null) {
                final float nextLevel = level;
                view.post(() -> view.updateLevel(nextLevel));
            }
            return true;
        }
        if ("ks.voice.text".equals(event)) {
            applyVoiceText(data);
            pushStateToView();
            return true;
        }
        if ("ks.voice.appearance".equals(event)) {
            appearanceHeard = true;
            applyAppearance(data);
            syncOverlay(true);
            pushStateToView();
            return true;
        }
        if ("ks.voice.match".equals(event)) {
            applyVoiceMatch(data);
            pushStateToView();
            return true;
        }
        return false;
    }

    synchronized void stop() {
        VoiceSkinView view = activeView;
        if (view != null) {
            view.post(view::dispose);
        }
        activeView = null;
        if (host != null && drawnMode != null) {
            try {
                host.hideOverlay(OVERLAY_KEY);
            } catch (UnsupportedOperationException | IllegalStateException ignored) {}
        }
        host = null;
        generation++;
        selected = false;
        skinHeard = false;
        following = false;
        appearanceHeard = false;
        overlayMode = "hidden";
        drawnMode = null;
        drawnFullOpaque = false;
        voiceState = "idle";
        assistantSlot = 0;
        companionScreen = false;
        level = 0f;
        command = "";
        answer = "";
        latestTool = "";
        streaming = false;
        announcement = false;
        clearSpeakerState();
        speakerPictureCache.clear();
        speakerPictureInFlightKey = "";
    }

    synchronized String drawnMode() {
        return drawnMode;
    }

    synchronized boolean isFullOverlayOpaque() {
        return backdropOpacity != null && backdropOpacity >= 1.0f;
    }

    synchronized VoiceSkinState snapshotState() {
        String cacheKey = speakerCacheKey(speakerId, speakerName);
        Bitmap pic = showSpeakerPicture && !cacheKey.isEmpty() ? speakerPictureCache.get(cacheKey) : null;
        return new VoiceSkinState(
            voiceState,
            command,
            answer,
            latestTool,
            streaming,
            announcement,
            speakerName,
            speakerColor,
            speakerId,
            showSpeakerName,
            showSpeakerPicture,
            pic,
            assistantSlot,
            companionScreen,
            appearanceTheme,
            backdropOpacity,
            textScale,
            reactive,
            paletteOption,
            showTools
        );
    }

    private void clearSpeakerState() {
        speakerName = "";
        speakerId = "";
        speakerColor = 0;
        showSpeakerName = false;
        showSpeakerPicture = false;
        speakerHasPicture = false;
    }

    private void applySettings(Map<String, Object> settings) {
        if (settings == null) return;
        Object tools = settings.get("voiceShowTools");
        if (tools instanceof Boolean) {
            showTools = (Boolean) tools;
        }
    }

    private void applyVoiceStateMeta(Map<?, ?> map) {
        if (map == null) return;
        if (map.containsKey("companion")) {
            companionScreen = Boolean.TRUE.equals(map.get("companion"));
        }
        if (map.containsKey("assistant")) {
            Object raw = map.get("assistant");
            assistantSlot = raw instanceof Number ? ((Number) raw).intValue() : 0;
        }
    }

    private void syncTurnSubscriptions() {
        if (host == null) return;
        if (selected != following) {
            following = selected;
            int currentGen = generation;
            for (String ev : TURN_EVENTS) {
                try {
                    if (following) host.subscribe(ev);
                    else host.unsubscribe(ev);
                } catch (IllegalArgumentException | UnsupportedOperationException | IllegalStateException ignored) {}
            }
            if (following) {
                try {
                    host.executeCommand("getVoiceAppearance", Collections.<String, Object>emptyMap(), (ok, data, error) -> {
                        synchronized (VoiceSkinController.this) {
                            if (currentGen == generation && host != null && ok && data instanceof Map && !appearanceHeard) {
                                applyAppearance((Map<?, ?>) data);
                                syncOverlay(true);
                                pushStateToView();
                            }
                        }
                    });
                    host.executeCommand("getVoiceText", Collections.<String, Object>emptyMap(), (ok, data, error) -> {
                        synchronized (VoiceSkinController.this) {
                            if (currentGen == generation && host != null && ok && data instanceof Map && command.isEmpty() && answer.isEmpty()) {
                                applyVoiceText((Map<?, ?>) data);
                                pushStateToView();
                            }
                        }
                    });
                    host.executeCommand("getVoiceMatch", Collections.<String, Object>emptyMap(), (ok, data, error) -> {
                        synchronized (VoiceSkinController.this) {
                            if (currentGen == generation && host != null && ok && data instanceof Map) {
                                applyVoiceMatch((Map<?, ?>) data);
                                pushStateToView();
                            }
                        }
                    });
                } catch (UnsupportedOperationException | IllegalStateException ignored) {}
            } else {
                level = 0f;
                command = "";
                answer = "";
                latestTool = "";
                streaming = false;
                announcement = false;
                voiceState = "idle";
                assistantSlot = 0;
                clearSpeakerState();
            }
        }
    }

    private void syncOverlay(boolean immediateSwap) {
        if (host == null) return;
        String want = selected && ("full".equals(overlayMode) || "docked".equals(overlayMode)) ? overlayMode : null;
        boolean wantFullOpaque = "full".equals(want) && isFullOverlayOpaque();

        if (want == null) {
            if (drawnMode == null) return;
            drawnMode = null;
            drawnFullOpaque = false;
            try {
                host.hideOverlay(OVERLAY_KEY);
            } catch (UnsupportedOperationException | IllegalStateException ignored) {}
            level = 0f;
            return;
        }

        boolean modeUnchanged = want.equals(drawnMode);
        boolean opaqueChanged = "full".equals(want) && wantFullOpaque != drawnFullOpaque;
        if (modeUnchanged && !opaqueChanged) {
            return;
        }

        drawnMode = want;
        drawnFullOpaque = wantFullOpaque;

        boolean isDocked = "docked".equals(want);
        boolean swapWithoutFade = immediateSwap && modeUnchanged && opaqueChanged;
        OverlaySpec spec = buildOverlaySpec(isDocked, wantFullOpaque, swapWithoutFade);
        try {
            host.showOverlay(OVERLAY_KEY, spec, new SkinFactory(isDocked));
        } catch (UnsupportedOperationException | IllegalStateException ignored) {
            drawnMode = null;
            drawnFullOpaque = false;
        }
    }

    private OverlaySpec buildOverlaySpec(boolean docked, boolean opaqueFull, boolean immediateSwap) {
        if (docked) {
            OverlaySpec spec = OverlaySpec.at(OverlaySpec.BOTTOM)
                .inset(compactDevice ? 10 : 18)
                .onTop(true)
                .touchable(false)
                .closeOnBack(false);
            try {
                spec.enter(OverlaySpec.SLIDE).exit(OverlaySpec.SLIDE).transitionDuration(220);
            } catch (LinkageError ignored) {}
            return spec;
        }

        OverlaySpec spec = OverlaySpec.fullScreen()
            .onTop(true)
            .touchable(false)
            .closeOnBack(false);
        try {
            spec.enter(immediateSwap ? OverlaySpec.NONE : OverlaySpec.FADE)
                .exit(OverlaySpec.FADE)
                .transitionDuration(260);
        } catch (LinkageError ignored) {}
        try {
            spec.opaque(opaqueFull);
        } catch (LinkageError ignored) {}
        return spec;
    }

    private void pushStateToView() {
        VoiceSkinView view = activeView;
        if (view != null) {
            final VoiceSkinState snap = snapshotState();
            view.post(() -> view.applyState(snap));
        }
    }

    private void pushI18nAndStateToView() {
        VoiceSkinView view = activeView;
        if (view != null) {
            final HearthI18n loc = this.i18n;
            final VoiceSkinState snap = snapshotState();
            view.post(() -> {
                view.updateI18n(loc);
                view.applyState(snap);
            });
        }
    }

    private void applyAppearance(Map<?, ?> map) {
        appearanceTheme = map.get("theme") instanceof String ? (String) map.get("theme") : "auto";
        backdropOpacity = map.get("background") instanceof Number ? ((Number) map.get("background")).floatValue() : null;
        textScale = map.get("textScale") instanceof Number ? ((Number) map.get("textScale")).floatValue() : 1.0f;
        reactive = !Boolean.FALSE.equals(map.get("reactive"));
    }

    private void applyVoiceText(Map<?, ?> map) {
        command = map.get("command") instanceof String ? ((String) map.get("command")).trim() : "";
        answer = map.get("answer") instanceof String ? ((String) map.get("answer")).trim() : "";
        streaming = Boolean.TRUE.equals(map.get("streaming"));
        announcement = Boolean.TRUE.equals(map.get("announcement"));
        Object tools = map.get("tools");
        if (tools instanceof List && !((List<?>) tools).isEmpty()) {
            Object last = ((List<?>) tools).get(((List<?>) tools).size() - 1);
            latestTool = last == null ? "" : String.valueOf(last).trim();
        } else {
            latestTool = "";
        }
    }

    private void applyVoiceMatch(Map<?, ?> payload) {
        if (payload == null) {
            clearSpeakerState();
            return;
        }
        if (Boolean.FALSE.equals(payload.get("enabled"))) {
            clearSpeakerState();
            return;
        }
        boolean wantName = Boolean.TRUE.equals(payload.get("show"));
        boolean wantPicture = Boolean.TRUE.equals(payload.get("showPicture"));
        if (!wantName && !wantPicture) {
            clearSpeakerState();
            return;
        }

        Object rawSpeaker = payload.get("speaker");
        String candidate = "";
        String id = "";
        int parsedColor = 0;
        boolean hasPicture = false;
        if (rawSpeaker instanceof Map) {
            Map<?, ?> speakerObj = (Map<?, ?>) rawSpeaker;
            candidate = nonEmptyString(speakerObj.get("name"));
            if (candidate.isEmpty()) {
                candidate = nonEmptyString(speakerObj.get("personName"));
            }
            Object rawId = speakerObj.get("id");
            if (rawId != null) {
                id = String.valueOf(rawId).trim();
            }
            parsedColor = HearthPalette.parseHexColor(nonEmptyString(speakerObj.get("color")));
            hasPicture = Boolean.TRUE.equals(speakerObj.get("picture"));
        } else if (rawSpeaker instanceof String) {
            candidate = ((String) rawSpeaker).trim();
        } else {
            clearSpeakerState();
            return;
        }

        String lower = candidate.toLowerCase(Locale.ROOT);
        if (candidate.isEmpty() || "unknown".equals(lower) || "unavailable".equals(lower) || "none".equals(lower)) {
            clearSpeakerState();
            return;
        }

        speakerName = candidate;
        speakerId = id;
        speakerColor = parsedColor;
        showSpeakerName = wantName;
        showSpeakerPicture = wantPicture;
        speakerHasPicture = hasPicture;

        if (showSpeakerPicture && speakerHasPicture) {
            maybeFetchSpeakerPicture(speakerId, speakerName);
        }
    }

    private void maybeFetchSpeakerPicture(String expectedId, String expectedName) {
        PluginHost h = this.host;
        if (h == null) return;
        final String cacheKey = speakerCacheKey(expectedId, expectedName);
        if (cacheKey.isEmpty() || speakerPictureCache.containsKey(cacheKey) || cacheKey.equals(speakerPictureInFlightKey)) {
            return;
        }
        speakerPictureInFlightKey = cacheKey;
        final int currentGen = this.generation;
        try {
            h.executeCommand("getSpeakerPicture", Collections.<String, Object>emptyMap(), (ok, data, error) -> {
                synchronized (VoiceSkinController.this) {
                    if (cacheKey.equals(speakerPictureInFlightKey)) {
                        speakerPictureInFlightKey = "";
                    }
                    if (currentGen != generation || host == null || !ok || !(data instanceof Map)) return;
                    Map<?, ?> result = (Map<?, ?>) data;
                    Object returnedIdObj = result.get("id");
                    String returnedId = returnedIdObj == null ? "" : String.valueOf(returnedIdObj).trim();
                    if (!expectedId.isEmpty() && !returnedId.isEmpty() && !expectedId.equals(returnedId)) {
                        return;
                    }
                    Object rawB64 = result.get("data");
                    if (!(rawB64 instanceof String) || ((String) rawB64).trim().isEmpty()) return;
                    Bitmap decoded = decodeBase64Bitmap((String) rawB64);
                    if (decoded == null) return;
                    speakerPictureCache.put(cacheKey, decoded);
                    if (cacheKey.equals(speakerCacheKey(speakerId, speakerName))) {
                        pushStateToView();
                    }
                }
            });
        } catch (UnsupportedOperationException | IllegalStateException ignored) {
            speakerPictureInFlightKey = "";
        }
    }

    private static Bitmap decodeBase64Bitmap(String base64) {
        try {
            byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
            if (bytes == null || bytes.length == 0) return null;
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String speakerCacheKey(String id, String name) {
        if (id != null && !id.isEmpty()) return id;
        if (name != null && !name.isEmpty()) return name.toLowerCase(Locale.ROOT);
        return "";
    }

    private static String nonEmptyString(Object value) {
        if (!(value instanceof String)) return "";
        return ((String) value).trim();
    }

    private Typeface loadCustomTypeface() {
        if (typefaceAttempted) return cachedTypeface;
        typefaceAttempted = true;
        if (host == null) return null;
        try {
            String path = host.assetPath("fonts/PlusJakartaSans.ttf");
            if (path != null && !path.isEmpty()) {
                File f = new File(path);
                if (f.isFile()) {
                    cachedTypeface = Typeface.createFromFile(f);
                }
            }
        } catch (Throwable ignored) {
            cachedTypeface = null;
        }
        return cachedTypeface;
    }

    static boolean isValidEntityId(String entityId) {
        if (entityId == null || entityId.isEmpty() || entityId.length() > 255) return false;
        int dot = entityId.indexOf('.');
        if (dot <= 0 || dot >= entityId.length() - 1 || entityId.indexOf('.', dot + 1) >= 0) return false;
        for (int i = 0; i < entityId.length(); i++) {
            if (i == dot) continue;
            char c = entityId.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_';
            if (!ok) return false;
        }
        return true;
    }

    private final class SkinFactory implements OverlayFactory {
        private final boolean docked;

        SkinFactory(boolean docked) {
            this.docked = docked;
        }

        @Override
        public View create(Context context, KsTheme theme) {
            VoiceSkinState snap;
            boolean compact;
            Typeface tf;
            HearthI18n strings;
            synchronized (VoiceSkinController.this) {
                snap = snapshotState();
                compact = compactDevice;
                tf = loadCustomTypeface();
                strings = i18n;
            }
            VoiceSkinView view = new VoiceSkinView(context, theme, docked, compact, tf, strings, snap);
            view.updateLevel(level);
            activeView = view;
            return view;
        }

        @Override
        public void onThemeChanged(View view, KsTheme theme) {
            if (view instanceof VoiceSkinView) {
                ((VoiceSkinView) view).onHostThemeChanged(theme);
            }
        }

        @Override
        public void onDestroy(View view) {
            if (view instanceof VoiceSkinView) {
                ((VoiceSkinView) view).dispose();
            }
            if (activeView == view) {
                activeView = null;
            }
        }
    }
}
