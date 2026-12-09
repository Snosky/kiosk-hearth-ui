// SPDX-License-Identifier: Apache-2.0
package fr.snosky.hearthui;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import me.jxl.kiosk.plugins.KioskPlugin;
import me.jxl.kiosk.plugins.PluginHost;

/**
 * Hearth UI Kiosk Satellite Plugin entry point.
 *
 * <p>Currently provides the Warm Glass / Warm Matte organic Voice Skin ({@code voice.skin} +
 * {@code voice.text}) with all four Hearth UI palettes, Voice Match speaker badges, and
 * adaptive sizing for compact 480p displays through wall-mounted tablets.
 */
public final class HearthUiPlugin implements KioskPlugin {
    private final VoiceSkinController voiceSkin = new VoiceSkinController();

    private PluginHost host;
    private Map<String, Object> rawSettings = new HashMap<>();
    private boolean compactDevice;

    @Override
    public synchronized void start(PluginHost host, Map<String, Object> settings) {
        this.host = host;
        this.rawSettings = settings == null ? new HashMap<>() : new HashMap<>(settings);
        this.compactDevice = false;

        try {
            host.subscribe("host.info");
        } catch (IllegalArgumentException | UnsupportedOperationException | IllegalStateException ignored) {}

        try {
            host.executeCommand("getDeviceInfo", Collections.<String, Object>emptyMap(), (ok, data, error) -> {
                synchronized (HearthUiPlugin.this) {
                    if (this.host == null || !ok || !(data instanceof Map)) return;
                    updateDeviceMetrics((Map<?, ?>) data);
                }
            });
        } catch (UnsupportedOperationException | IllegalStateException ignored) {}

        voiceSkin.start(host, this.rawSettings, this.compactDevice);
    }

    @Override
    public synchronized void configure(Map<String, Object> settings) {
        if (host == null) return;
        this.rawSettings = settings == null ? new HashMap<>() : new HashMap<>(settings);
        voiceSkin.configure(this.rawSettings);
    }

    @Override
    public synchronized void execute(String command, Map<String, Object> arguments) {
        // Reserved for future Hearth UI plugin commands.
    }

    @Override
    public synchronized void onEvent(String event, Map<String, Object> payload) {
        if (host == null || event == null) return;
        Map<String, Object> data = payload == null ? Collections.emptyMap() : payload;

        if ("ks.host.info".equals(event)) {
            updateDeviceMetrics(data);
            return;
        }
        if (event.startsWith("ks.voice.") || event.startsWith("ks.ha.entity.")) {
            voiceSkin.onEvent(event, data);
        }
    }

    @Override
    public synchronized void stop() {
        voiceSkin.stop();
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

    private void updateDeviceMetrics(Map<?, ?> info) {
        boolean detected = detectSmallOrLowRam(info);
        if (detected != compactDevice) {
            compactDevice = detected;
            voiceSkin.setCompactDevice(detected);
        }
    }

    private static boolean detectSmallOrLowRam(Map<?, ?> info) {
        if (Boolean.TRUE.equals(info.get("lowRam"))) {
            return true;
        }
        Object wObj = info.get("width");
        Object hObj = info.get("height");
        int w = wObj instanceof Number ? ((Number) wObj).intValue() : 0;
        int h = hObj instanceof Number ? ((Number) hObj).intValue() : 0;
        return (w > 0 && w <= 960) || (h > 0 && h <= 540);
    }
}
