// SPDX-License-Identifier: Apache-2.0
package fr.snosky.hearthui;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import me.jxl.kiosk.plugins.KioskPlugin;
import me.jxl.kiosk.plugins.PluginHost;

/**
 * Hearth UI Kiosk Satellite Plugin entry point.
 *
 * <p>Provides:
 * <ul>
 *   <li>Warm Glass / Warm Matte organic Voice Skin ({@code voice.skin} + {@code voice.text})</li>
 *   <li>Live published card data ({@code data.i18n}, {@code data.clock}, {@code data.agenda})</li>
 *   <li>Interactive native modal overlays ({@code openDropdown}, {@code openAlarmKeypad},
 *       {@code openClimate})</li>
 * </ul>
 */
public final class HearthUiPlugin implements KioskPlugin {
    static final String CARD_DATA_I18N = "i18n";
    static final String CARD_DATA_CLOCK = "clock";

    static final String CMD_OPEN_DROPDOWN = "openDropdown";
    static final String CMD_OPEN_ALARM_KEYPAD = "openAlarmKeypad";
    static final String CMD_OPEN_CLIMATE = "openClimate";
    static final String CMD_CLOSE_MODAL = "closeModal";
    static final String CMD_REFRESH_AGENDA = "refreshAgenda";

    private final VoiceSkinController voiceSkin = new VoiceSkinController();
    private final ModalOverlayController modalOverlay = new ModalOverlayController();
    private final AgendaController agenda = new AgendaController();

    private PluginHost host;
    private Map<String, Object> rawSettings = new HashMap<>();
    private Map<String, Object> effectiveSettings = new HashMap<>();
    private Map<?, ?> deviceInfo = Collections.emptyMap();
    private HearthI18n i18n;
    private boolean compactDevice;
    private Map<String, Object> lastPublishedClock;
    private Thread tickerThread;
    private volatile boolean running;

    @Override
    public synchronized void start(PluginHost host, Map<String, Object> settings) {
        this.host = host;
        this.rawSettings = settings == null ? new HashMap<>() : new HashMap<>(settings);
        this.deviceInfo = Collections.emptyMap();
        this.effectiveSettings = DeviceSettingsResolver.resolveEffectiveSettings(this.rawSettings, this.deviceInfo);
        this.i18n = HearthI18n.load(host);
        this.compactDevice = false;
        this.lastPublishedClock = null;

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

        publishI18nData();
        publishClockData(true);

        String paletteOpt = stringSetting(this.effectiveSettings, "voicePalette", HearthPalette.OPT_WALNUT_HONEY);
        voiceSkin.start(host, this.effectiveSettings, this.compactDevice);
        modalOverlay.attach(host, paletteOpt, this.compactDevice, this.i18n);
        agenda.attach(host, this.effectiveSettings, this.i18n, System.currentTimeMillis());

        startTickerThread();
    }

    @Override
    public synchronized void configure(Map<String, Object> settings) {
        if (host == null) return;
        this.rawSettings = settings == null ? new HashMap<>() : new HashMap<>(settings);
        this.effectiveSettings = DeviceSettingsResolver.resolveEffectiveSettings(this.rawSettings, this.deviceInfo);
        this.i18n = HearthI18n.load(host);
        String paletteOpt = stringSetting(this.effectiveSettings, "voicePalette", HearthPalette.OPT_WALNUT_HONEY);

        publishI18nData();
        voiceSkin.configure(this.effectiveSettings);
        modalOverlay.configure(paletteOpt, this.i18n);
        agenda.configure(this.effectiveSettings, this.i18n, System.currentTimeMillis());
    }

    @Override
    public synchronized void execute(String command, Map<String, Object> arguments) {
        if (host == null || command == null) return;
        if (CMD_OPEN_DROPDOWN.equals(command)) {
            modalOverlay.openDropdown(commandArg(arguments, 0, ""));
        } else if (CMD_OPEN_ALARM_KEYPAD.equals(command)) {
            String alarmEntity = commandArg(arguments, 0, "");
            String pauseEntity = commandArg(arguments, 1, "_");
            String openingsEntity = commandArg(arguments, 2, "_");
            modalOverlay.openAlarmKeypad(alarmEntity, pauseEntity, openingsEntity);
        } else if (CMD_OPEN_CLIMATE.equals(command)) {
            String climateEntity = commandArg(arguments, 0, "");
            String windowEntity = commandArg(arguments, 1, "_");
            modalOverlay.openClimate(climateEntity, windowEntity);
        } else if (CMD_CLOSE_MODAL.equals(command)) {
            modalOverlay.close();
        } else if (CMD_REFRESH_AGENDA.equals(command)) {
            agenda.refreshNow(System.currentTimeMillis());
        }
    }

    @Override
    public synchronized void onEvent(String event, Map<String, Object> payload) {
        if (host == null || event == null) return;
        Map<String, Object> data = payload == null ? Collections.emptyMap() : payload;

        if ("ks.host.info".equals(event)) {
            updateDeviceMetrics(data);
            return;
        }
        if (event.startsWith("ks.ha.entity.")) {
            String entityId = event.substring("ks.ha.entity.".length());
            modalOverlay.onEntityEvent(entityId, data);
        }
        if (event.startsWith("ks.voice.") || event.startsWith("ks.ha.entity.")) {
            voiceSkin.onEvent(event, data);
        }
    }

    @Override
    public synchronized void stop() {
        running = false;
        if (tickerThread != null) {
            tickerThread.interrupt();
            tickerThread = null;
        }
        modalOverlay.close();
        agenda.detach();
        voiceSkin.stop();
        lastPublishedClock = null;
        deviceInfo = Collections.emptyMap();
        effectiveSettings = new HashMap<>();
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

    private void startTickerThread() {
        running = true;
        Thread t = new Thread(() -> {
            long lastClockMs = System.currentTimeMillis();
            long lastAgendaMs = lastClockMs;
            while (running) {
                try {
                    Thread.sleep(1000L);
                } catch (InterruptedException e) {
                    if (!running) break;
                }
                if (!running) break;
                long now = System.currentTimeMillis();
                synchronized (HearthUiPlugin.this) {
                    if (host == null) break;
                    if (modalOverlay.hasActiveModal()) {
                        modalOverlay.tick(now);
                    }
                    if (now - lastClockMs >= 15000L) {
                        lastClockMs = now;
                        publishClockData(false);
                    }
                    long agendaStep = agenda.needsQuickRetry() ? 15000L : 60000L;
                    if (now - lastAgendaMs >= agendaStep) {
                        lastAgendaMs = now;
                        agenda.maybeRefresh(now);
                    }
                }
            }
        }, "hearth-ui-ticker");
        t.setDaemon(true);
        tickerThread = t;
        t.start();
    }

    private void publishI18nData() {
        if (host == null || i18n == null) return;
        try {
            host.publishCardData(CARD_DATA_I18N, i18n.cardDataMap());
        } catch (UnsupportedOperationException | IllegalStateException ignored) {}
    }

    private void publishClockData(boolean force) {
        if (host == null) return;
        Map<String, Object> next = buildClockCardData(System.currentTimeMillis(), Locale.getDefault());
        if (!force && next.equals(lastPublishedClock)) return;
        lastPublishedClock = next;
        try {
            host.publishCardData(CARD_DATA_CLOCK, next);
        } catch (UnsupportedOperationException | IllegalStateException ignored) {}
    }

    static Map<String, Object> buildClockCardData(long epochMs, Locale locale) {
        Locale loc = locale == null ? Locale.getDefault() : locale;
        Date now = new Date(epochMs);

        DateFormat localeTimeFmt = DateFormat.getTimeInstance(DateFormat.SHORT, loc);
        SimpleDateFormat fmt24 = new SimpleDateFormat("HH:mm", loc);
        SimpleDateFormat fmt12 = new SimpleDateFormat("h:mm a", loc);
        SimpleDateFormat dateShortFmt = new SimpleDateFormat("EEE d MMM", loc);
        SimpleDateFormat dateFullFmt = new SimpleDateFormat("EEEE d MMMM", loc);

        Map<String, Object> out = new HashMap<>();
        out.put("time", localeTimeFmt.format(now));
        out.put("time24", fmt24.format(now));
        out.put("time12", fmt12.format(now));
        out.put("date", capitalizeFirst(dateShortFmt.format(now), loc));
        out.put("dateFull", capitalizeFirst(dateFullFmt.format(now), loc));
        return out;
    }

    private static String capitalizeFirst(String s, Locale loc) {
        if (s == null || s.isEmpty()) return "";
        return s.substring(0, 1).toUpperCase(loc) + s.substring(1);
    }

    private void updateDeviceMetrics(Map<?, ?> info) {
        if (info != null) {
            this.deviceInfo = new HashMap<>(info);
        }
        boolean detected = detectSmallOrLowRam(info);
        if (detected != compactDevice) {
            compactDevice = detected;
            voiceSkin.setCompactDevice(detected);
            modalOverlay.setCompactDevice(detected);
        }
        Map<String, Object> nextEffective = DeviceSettingsResolver.resolveEffectiveSettings(this.rawSettings, this.deviceInfo);
        if (!nextEffective.equals(this.effectiveSettings)) {
            this.effectiveSettings = nextEffective;
            voiceSkin.configure(this.effectiveSettings);
            modalOverlay.configure(
                stringSetting(this.effectiveSettings, "voicePalette", HearthPalette.OPT_WALNUT_HONEY),
                this.i18n
            );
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

    private static String stringSetting(Map<String, Object> settings, String key, String fallback) {
        if (settings == null) return fallback;
        Object val = settings.get(key);
        if (val instanceof String && !((String) val).trim().isEmpty()) {
            return ((String) val).trim();
        }
        return fallback;
    }

    private static String commandArg(Map<String, Object> arguments, int index, String fallback) {
        if (arguments == null) return fallback;
        Object argsObj = arguments.get("args");
        if (argsObj instanceof List) {
            List<?> list = (List<?>) argsObj;
            if (index >= 0 && index < list.size() && list.get(index) != null) {
                return String.valueOf(list.get(index));
            }
        }
        Object direct = arguments.get(String.valueOf(index));
        if (direct != null) return String.valueOf(direct);
        return fallback;
    }
}
