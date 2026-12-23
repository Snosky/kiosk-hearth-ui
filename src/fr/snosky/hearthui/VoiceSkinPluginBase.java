// SPDX-License-Identifier: Apache-2.0
package fr.snosky.hearthui;

import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import me.jxl.kiosk.plugins.KioskPlugin;
import me.jxl.kiosk.plugins.PluginHost;

/**
 * Shared entry point base class for Hearth UI themed Voice Skin plugins.
 *
 * <p>Each companion Voice Skin plugin pins a single Hearth UI color palette
 * ({@code Walnut & Honey}, {@code Nocturnal Plum}, {@code Bronze & Espresso}, or
 * {@code Warm Stone}) so users can pick them independently for Assistant 1 and
 * Assistant 2 in Kiosk Satellite without any palette settings.
 */
public abstract class VoiceSkinPluginBase implements KioskPlugin {
    private final VoiceSkinController voiceSkin;

    private PluginHost host;
    private Map<String, Object> rawSettings = new HashMap<>();
    private Map<?, ?> deviceInfo = Collections.emptyMap();
    private HearthI18n i18n;
    private String haLanguage = "";
    private boolean haConfigLoaded;
    private boolean haConfigInFlight;
    private String activeLanguage = "";
    private Locale activeLocale;
    private boolean controllerStarted;
    private int sessionGeneration;
    private boolean compactDevice;

    protected VoiceSkinPluginBase(String paletteOption) {
        this.voiceSkin = new VoiceSkinController(paletteOption);
    }

    @Override
    public synchronized void start(PluginHost host, Map<String, Object> settings) {
        this.host = host;
        this.sessionGeneration++;
        this.rawSettings = settings == null ? new HashMap<>() : new HashMap<>(settings);
        this.deviceInfo = Collections.emptyMap();
        this.haLanguage = "";
        this.haConfigLoaded = false;
        this.haConfigInFlight = false;
        this.activeLanguage = "";
        this.activeLocale = null;
        this.controllerStarted = false;
        this.compactDevice = false;

        applyLanguageIfNeeded(true, false);

        try {
            host.subscribe("host.info");
        } catch (IllegalArgumentException | UnsupportedOperationException | IllegalStateException ignored) {}

        final int startGen = this.sessionGeneration;
        try {
            host.executeCommand("getDeviceInfo", Collections.<String, Object>emptyMap(), (ok, data, error) -> {
                synchronized (VoiceSkinPluginBase.this) {
                    if (this.host == null || startGen != this.sessionGeneration || !ok || !(data instanceof Map)) return;
                    updateDeviceMetrics((Map<?, ?>) data);
                }
            });
        } catch (UnsupportedOperationException | IllegalStateException ignored) {}

        voiceSkin.start(host, this.rawSettings, this.compactDevice, this.i18n);
        this.controllerStarted = true;
        fetchHaConfig();
    }

    @Override
    public synchronized void configure(Map<String, Object> settings) {
        if (host == null) return;
        this.rawSettings = settings == null ? new HashMap<>() : new HashMap<>(settings);
        applyLanguageIfNeeded(true, false);
        voiceSkin.configure(this.rawSettings, this.i18n);
        if (!haConfigLoaded && !haConfigInFlight && isAutoLanguageSelected()) {
            fetchHaConfig();
        }
    }

    @Override
    public synchronized void execute(String command, Map<String, Object> arguments) {
        // Voice Skin plugins expose no custom commands.
    }

    @Override
    public synchronized void onEvent(String event, Map<String, Object> payload) {
        if (host == null || event == null) return;
        Map<String, Object> data = payload == null ? Collections.emptyMap() : payload;
        if ("ks.host.info".equals(event)) {
            updateDeviceMetrics(data);
            return;
        }
        if (event.startsWith("ks.voice.")) {
            voiceSkin.onEvent(event, data);
        }
    }

    @Override
    public synchronized void stop() {
        sessionGeneration++;
        controllerStarted = false;
        voiceSkin.stop();
        deviceInfo = Collections.emptyMap();
        haLanguage = "";
        haConfigLoaded = false;
        haConfigInFlight = false;
        activeLanguage = "";
        activeLocale = null;
        host = null;
    }

    /** Exposed for unit tests. */
    synchronized String voiceSkinDrawnMode() {
        return voiceSkin.drawnMode();
    }

    /** Exposed for unit tests. */
    synchronized VoiceSkinState currentVoiceSkinState() {
        return voiceSkin.snapshotState();
    }

    private boolean isAutoLanguageSelected() {
        String langSetting = stringSetting(this.rawSettings, "language", HearthI18n.OPT_AUTO);
        return HearthI18n.normalizeLanguageCode(langSetting).isEmpty();
    }

    private void fetchHaConfig() {
        if (host == null || haConfigInFlight) return;
        haConfigInFlight = true;
        final int reqGen = this.sessionGeneration;
        HaServiceClient.getConfig(host, (ok, data, error) -> {
            synchronized (VoiceSkinPluginBase.this) {
                if (this.host == null || reqGen != this.sessionGeneration) return;
                this.haConfigInFlight = false;
                if (!ok || !(data instanceof Map)) return;
                this.haConfigLoaded = true;
                String extracted = extractHaLanguage((Map<?, ?>) data);
                if (!extracted.equals(this.haLanguage)) {
                    this.haLanguage = extracted;
                    applyLanguageIfNeeded(false, true);
                }
            }
        });
    }

    private static String extractHaLanguage(Map<?, ?> data) {
        if (data == null) return "";
        Object raw = data.get("language");
        if (!(raw instanceof String) && data.get("result") instanceof Map) {
            raw = ((Map<?, ?>) data.get("result")).get("language");
        }
        return raw instanceof String ? HearthI18n.normalizeLanguageCode((String) raw) : "";
    }

    private boolean applyLanguageIfNeeded(boolean force, boolean notifyController) {
        if (host == null) return false;
        String langSetting = stringSetting(this.rawSettings, "language", HearthI18n.OPT_AUTO);
        Locale deviceLocale = HearthI18n.defaultDisplayLocale();
        String nextLang = HearthI18n.resolveLanguage(langSetting, this.deviceInfo, this.haLanguage, deviceLocale);
        Locale nextLocale = HearthI18n.localeForLanguage(nextLang, deviceLocale);

        if (!force && nextLang.equals(this.activeLanguage) && nextLocale.equals(this.activeLocale)) {
            return false;
        }
        this.activeLanguage = nextLang;
        this.activeLocale = nextLocale;
        this.i18n = HearthI18n.loadForLocale(host, nextLang, nextLocale);
        if (notifyController && controllerStarted) {
            voiceSkin.setI18n(this.i18n);
        }
        return true;
    }

    private void updateDeviceMetrics(Map<?, ?> info) {
        if (info != null) {
            this.deviceInfo = new HashMap<>(info);
        }
        boolean detected = detectSmallOrLowRam(info);
        if (detected != compactDevice) {
            compactDevice = detected;
            voiceSkin.setCompactDevice(detected);
        }
        applyLanguageIfNeeded(false, true);
    }

    private static boolean detectSmallOrLowRam(Map<?, ?> info) {
        if (info == null) return false;
        if (Boolean.TRUE.equals(info.get("lowRam"))) return true;
        Object wObj = info.get("width");
        Object hObj = info.get("height");
        int w = wObj instanceof Number ? ((Number) wObj).intValue() : 0;
        int h = hObj instanceof Number ? ((Number) hObj).intValue() : 0;
        return (w > 0 && w <= 960) || (h > 0 && h <= 540);
    }

    private static String stringSetting(Map<String, Object> settings, String key, String fallback) {
        if (settings == null) return fallback;
        Object val = settings.get(key);
        if (val instanceof String && !((String) val).trim().isEmpty()) {
            return ((String) val).trim();
        }
        return fallback;
    }
}
