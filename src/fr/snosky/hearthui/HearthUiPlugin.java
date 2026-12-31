// SPDX-License-Identifier: Apache-2.0
package fr.snosky.hearthui;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import me.jxl.kiosk.plugins.KioskPlugin;
import me.jxl.kiosk.plugins.PluginHost;
import me.jxl.kiosk.plugins.VisualizerSpec;

/**
 * Hearth UI Kiosk Satellite Plugin entry point.
 *
 * <p>Provides:
 * <ul>
 *   <li>Warm Glass / Warm Matte native dashboard skins, cards, and starter templates</li>
 *   <li>Now Playing music visualizers ({@code hearth_ember_bars}, {@code hearth_organic_wave})</li>
 *   <li>Live published card data ({@code data.i18n}, {@code data.clock}, {@code data.agenda})
 *       with visibility gating, active-user calendar privacy, and per-card settings discovery</li>
 *   <li>Offline QR code texture renderer ({@code qr_code})</li>
 *   <li>Interactive native modal overlays ({@code openDropdown}, {@code openAlarmKeypad},
 *       {@code openClimate})</li>
 * </ul>
 */
public final class HearthUiPlugin implements KioskPlugin {
    static final String CARD_DATA_I18N = "i18n";
    static final String CARD_DATA_CLOCK = "clock";
    static final String CARD_KEY_CLOCK_WEATHER = "clock-weather";
    static final String CARD_KEY_AGENDA = "agenda";

    static final String CMD_OPEN_DROPDOWN = "openDropdown";
    static final String CMD_OPEN_ALARM_KEYPAD = "openAlarmKeypad";
    static final String CMD_ALARM_KEYPAD_ACTION = "alarmKeypadAction";
    static final String CMD_OPEN_CLIMATE = "openClimate";
    static final String CMD_CLOSE_MODAL = "closeModal";
    static final String CMD_REFRESH_AGENDA = "refreshAgenda";
    static final String CMD_BUTTON_BAR_TAP = "buttonBarTap";

    private final ModalOverlayController modalOverlay = new ModalOverlayController();
    private final AgendaController agenda = new AgendaController();
    private final AlarmKeypadStateController alarmKeypad = new AlarmKeypadStateController();

    private PluginHost host;
    private Map<String, Object> rawSettings = new HashMap<>();
    private Map<?, ?> deviceInfo = Collections.emptyMap();
    private HearthI18n i18n;
    private String haLanguage = "";
    private boolean haConfigLoaded;
    private boolean haConfigInFlight;
    private String activeLanguage = "";
    private Locale activeLocale;
    private boolean controllersAttached;
    private int sessionGeneration;
    private boolean compactDevice;
    private boolean cardStateSupported;
    private boolean clockCardShown = true;
    private boolean agendaCardPlaced = true;
    private boolean agendaCardShown = true;
    private Map<String, Object> lastPublishedClock;
    private Thread tickerThread;
    private volatile boolean running;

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
        this.controllersAttached = false;
        this.compactDevice = false;
        this.cardStateSupported = false;
        this.clockCardShown = true;
        this.agendaCardPlaced = true;
        this.agendaCardShown = true;
        this.lastPublishedClock = null;

        applyLanguageIfNeeded(true, false);

        safeSubscribe("host.info");
        safeSubscribe("dashboard.cards");
        safeSubscribe("cards.settings");
        safeSubscribe("calendars.state");
        safeSubscribe("user.state");

        final int startGen = this.sessionGeneration;
        try {
            host.executeCommand("getDeviceInfo", Collections.<String, Object>emptyMap(), (ok, data, error) -> {
                synchronized (HearthUiPlugin.this) {
                    if (this.host == null || startGen != this.sessionGeneration || !ok || !(data instanceof Map)) return;
                    updateDeviceMetrics((Map<?, ?>) data);
                }
            });
        } catch (UnsupportedOperationException | IllegalStateException ignored) {}

        try {
            host.executeCommand("getCardState", Collections.<String, Object>emptyMap(), (ok, data, error) -> {
                synchronized (HearthUiPlugin.this) {
                    if (this.host == null || startGen != this.sessionGeneration || !ok || !(data instanceof Map)) return;
                    updateCardState((Map<?, ?>) data);
                }
            });
        } catch (UnsupportedOperationException | IllegalStateException ignored) {}

        modalOverlay.attach(host, HearthPalette.OPT_FOLLOW_KS, this.compactDevice, this.i18n);
        alarmKeypad.attach(host, this.i18n);
        agenda.attach(host, this.i18n, System.currentTimeMillis());
        this.controllersAttached = true;

        refreshCardSettings(startGen);

        try {
            host.publishCardRenderer(QrCodeCardRenderer.RENDERER_KEY, QrCodeCardRenderer::new);
        } catch (UnsupportedOperationException | IllegalStateException ignored) {}

        publishVisualizers();

        fetchHaConfig();
        startTickerThread();
    }

    private void safeSubscribe(String event) {
        if (host == null) return;
        try {
            host.subscribe(event);
        } catch (IllegalArgumentException | UnsupportedOperationException | IllegalStateException ignored) {}
    }

    private void publishVisualizers() {
        if (host == null) return;
        try {
            host.publishVisualizer(
                HearthBarsVisualizerView.KEY,
                HearthBarsVisualizerView.TITLE,
                new VisualizerSpec()
                    .bands(HearthBarsVisualizerView.BANDS)
                    .framesPerSecond(60)
                    .thumbnail(HearthBarsVisualizerView.THUMBNAIL),
                (context, theme) -> new HearthBarsVisualizerView(context)
            );
            host.publishVisualizer(
                HearthWaveVisualizerView.KEY,
                HearthWaveVisualizerView.TITLE,
                new VisualizerSpec()
                    .bands(HearthWaveVisualizerView.BANDS)
                    .framesPerSecond(60)
                    .thumbnail(HearthWaveVisualizerView.THUMBNAIL),
                (context, theme) -> new HearthWaveVisualizerView(context)
            );
        } catch (UnsupportedOperationException | LinkageError | IllegalStateException ignored) {}
    }

    private void removeVisualizers() {
        if (host == null) return;
        try {
            host.removeVisualizer(HearthBarsVisualizerView.KEY);
            host.removeVisualizer(HearthWaveVisualizerView.KEY);
        } catch (UnsupportedOperationException | LinkageError | IllegalStateException ignored) {}
    }

    private void refreshCardSettings(final int expectedGen) {
        if (host == null) return;
        try {
            host.executeCommand("getCardSettings", Collections.<String, Object>emptyMap(), (ok, data, error) -> {
                synchronized (HearthUiPlugin.this) {
                    if (this.host == null || expectedGen != this.sessionGeneration || !ok || !(data instanceof Map)) {
                        return;
                    }
                    Set<String> extraCalendars = extractAgendaCardCalendars((Map<?, ?>) data);
                    agenda.setExtraCardCalendars(extraCalendars, System.currentTimeMillis());
                }
            });
        } catch (UnsupportedOperationException | IllegalStateException ignored) {}
    }

    static Set<String> extractAgendaCardCalendars(Map<?, ?> data) {
        if (data == null) return Collections.emptySet();
        Object cardsObj = data.get("cards");
        if (!(cardsObj instanceof Map)) return Collections.emptySet();
        Object agendaListObj = ((Map<?, ?>) cardsObj).get(CARD_KEY_AGENDA);
        if (!(agendaListObj instanceof List)) return Collections.emptySet();

        Set<String> ids = new HashSet<>();
        for (Object cardObj : (List<?>) agendaListObj) {
            if (!(cardObj instanceof Map)) continue;
            Object calsObj = ((Map<?, ?>) cardObj).get("calendars");
            if (!(calsObj instanceof List)) continue;
            for (Object item : (List<?>) calsObj) {
                String eid = null;
                if (item instanceof String) {
                    eid = ((String) item).trim();
                } else if (item instanceof Map) {
                    Object raw = ((Map<?, ?>) item).get("entity");
                    if (raw instanceof String) eid = ((String) raw).trim();
                }
                if (eid != null && eid.startsWith("calendar.")) {
                    ids.add(eid);
                }
            }
        }
        return ids;
    }

    @Override
    public synchronized void configure(Map<String, Object> settings) {
        if (host == null) return;
        this.rawSettings = settings == null ? new HashMap<>() : new HashMap<>(settings);
        applyLanguageIfNeeded(true, false);

        modalOverlay.configure(HearthPalette.OPT_FOLLOW_KS, this.i18n);
        alarmKeypad.configure(this.i18n);
        agenda.configure(this.i18n, System.currentTimeMillis());
        if (!haConfigLoaded && !haConfigInFlight && isAutoLanguageSelected()) {
            fetchHaConfig();
        }
    }

    @Override
    public synchronized void execute(String command, Map<String, Object> arguments) {
        if (host == null || command == null) return;
        safeLog("execute command=" + command + " arguments=" + arguments);
        if (CMD_OPEN_DROPDOWN.equals(command)) {
            modalOverlay.openDropdown(commandArg(arguments, 0, ""));
        } else if (CMD_OPEN_ALARM_KEYPAD.equals(command)) {
            String alarmEntity = commandArg(arguments, 0, "");
            String pauseEntity = commandArg(arguments, 1, "_");
            String openingsEntity = commandArg(arguments, 2, "_");
            modalOverlay.openAlarmKeypad(alarmEntity, pauseEntity, openingsEntity);
        } else if (CMD_ALARM_KEYPAD_ACTION.equals(command)) {
            String entityId = commandArg(arguments, 0, "");
            String action = commandArg(arguments, 1, "");
            String value = commandArg(arguments, 2, "");
            alarmKeypad.handleAction(entityId, action, value, System.currentTimeMillis());
        } else if (CMD_OPEN_CLIMATE.equals(command)) {
            String climateEntity = commandArg(arguments, 0, "");
            String windowEntity = commandArg(arguments, 1, "_");
            modalOverlay.openClimate(climateEntity, windowEntity);
        } else if (CMD_CLOSE_MODAL.equals(command)) {
            modalOverlay.close();
        } else if (CMD_REFRESH_AGENDA.equals(command)) {
            agenda.refreshNow(System.currentTimeMillis());
        } else if (CMD_BUTTON_BAR_TAP.equals(command)) {
            handleButtonBarTap(
                commandArg(arguments, 0, ""),
                commandArg(arguments, 1, "_"),
                commandArg(arguments, 2, "_")
            );
        }
    }

    private void handleButtonBarTap(String entityId, String serviceSpec, String dataSpec) {
        if (host == null) return;
        String eid = entityId == null ? "" : entityId.trim();
        String svc = serviceSpec == null ? "" : serviceSpec.trim();
        String rawData = dataSpec == null ? "" : dataSpec.trim();
        if ("_".equals(eid)) eid = "";
        if ("_".equals(svc)) svc = "";
        if ("_".equals(rawData)) rawData = "";

        if (!svc.isEmpty()) {
            int dot = svc.indexOf('.');
            if (dot > 0 && dot < svc.length() - 1) {
                String domain = svc.substring(0, dot).trim();
                String service = svc.substring(dot + 1).trim();
                String target = VoiceSkinController.isValidEntityId(eid) ? eid : null;
                Map<String, Object> serviceData = parseKeyValueServiceData(rawData);
                HaServiceClient.callService(host, domain, service, serviceData, target, null);
                return;
            }
        }
        if (VoiceSkinController.isValidEntityId(eid)) {
            HaServiceClient.toggleEntity(host, eid, null);
        }
    }

    static Map<String, Object> parseKeyValueServiceData(String raw) {
        if (raw == null || raw.trim().isEmpty()) return null;
        Map<String, Object> out = new HashMap<>();
        String[] parts = raw.split("[,;]");
        for (String part : parts) {
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            String k = part.substring(0, eq).trim();
            String v = part.substring(eq + 1).trim();
            if (k.isEmpty()) continue;
            if ("true".equalsIgnoreCase(v)) {
                out.put(k, Boolean.TRUE);
            } else if ("false".equalsIgnoreCase(v)) {
                out.put(k, Boolean.FALSE);
            } else {
                try {
                    if (v.indexOf('.') >= 0) {
                        out.put(k, Double.valueOf(v));
                    } else {
                        out.put(k, Long.valueOf(v));
                    }
                } catch (NumberFormatException ignored) {
                    out.put(k, v);
                }
            }
        }
        return out.isEmpty() ? null : out;
    }

    private void safeLog(String message) {
        if (host == null) return;
        try {
            host.log(message);
        } catch (Throwable ignored) {}
    }

    @Override
    public synchronized void onEvent(String event, Map<String, Object> payload) {
        if (host == null || event == null) return;
        Map<String, Object> data = payload == null ? Collections.emptyMap() : payload;

        if ("ks.host.info".equals(event)) {
            updateDeviceMetrics(data);
            return;
        }
        if ("ks.dashboard.cards".equals(event)) {
            updateCardState(data);
            return;
        }
        if ("ks.cards.settings".equals(event)) {
            refreshCardSettings(this.sessionGeneration);
            return;
        }
        if ("ks.calendars.state".equals(event)) {
            agenda.onCalendarsStateEvent(data, System.currentTimeMillis());
            return;
        }
        if ("ks.user.state".equals(event)) {
            if (!cardStateSupported || agendaCardPlaced) {
                agenda.onActiveUserChanged(System.currentTimeMillis());
            }
            return;
        }
        if ("overlay.closed".equals(event)) {
            modalOverlay.onOverlayClosed(data);
            return;
        }
        if (("ks.ha.subscription." + ModalOverlayController.DISCOVER_SUB_KEY).equals(event)) {
            modalOverlay.onDiscoverySubscriptionEvent(data);
            return;
        }
        if (event.startsWith("ks.ha.entity.")) {
            String entityId = event.substring("ks.ha.entity.".length());
            modalOverlay.onEntityEvent(entityId, data);
        }
    }

    @Override
    public synchronized void stop() {
        running = false;
        sessionGeneration++;
        controllersAttached = false;
        if (tickerThread != null) {
            tickerThread.interrupt();
            tickerThread = null;
        }
        modalOverlay.close();
        alarmKeypad.detach();
        agenda.detach();
        removeVisualizers();
        try {
            host.removeCardRenderer(QrCodeCardRenderer.RENDERER_KEY);
        } catch (UnsupportedOperationException | IllegalStateException ignored) {}
        lastPublishedClock = null;
        cardStateSupported = false;
        clockCardShown = true;
        agendaCardPlaced = true;
        agendaCardShown = true;
        deviceInfo = Collections.emptyMap();
        haLanguage = "";
        haConfigLoaded = false;
        haConfigInFlight = false;
        activeLanguage = "";
        activeLocale = null;
        host = null;
    }

    /** Exposed for unit tests. */
    synchronized String activeLanguage() {
        return activeLanguage;
    }

    /** Exposed for unit tests. */
    synchronized boolean isClockCardShown() {
        return clockCardShown;
    }

    /** Exposed for unit tests. */
    synchronized boolean isAgendaCardPlaced() {
        return agendaCardPlaced;
    }

    /** Exposed for unit tests. */
    synchronized boolean isAgendaCardShown() {
        return agendaCardShown;
    }

    /** Exposed for unit tests. */
    synchronized List<String> currentAlarmOpenSensorLabels() {
        return modalOverlay.currentAlarmOpenSensorLabels();
    }

    private void startTickerThread() {
        running = true;
        Thread t = new Thread(() -> {
            long lastConfigRetryMs = System.currentTimeMillis();
            long lastAgendaMs = lastConfigRetryMs;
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
                    if (alarmKeypad.hasActiveBuffer()) {
                        alarmKeypad.tick(now);
                    }
                    if (clockCardShown) {
                        publishClockData(false);
                    }
                    if (now - lastConfigRetryMs >= 15000L) {
                        lastConfigRetryMs = now;
                        if (!haConfigLoaded && !haConfigInFlight && isAutoLanguageSelected()) {
                            fetchHaConfig();
                        }
                    }
                    if (!cardStateSupported || agendaCardShown) {
                        long agendaStep = agenda.needsQuickRetry() ? 15000L : 60000L;
                        if (now - lastAgendaMs >= agendaStep) {
                            lastAgendaMs = now;
                            agenda.maybeRefresh(now);
                        }
                    }
                }
            }
        }, "hearth-ui-ticker");
        t.setDaemon(true);
        tickerThread = t;
        t.start();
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
            synchronized (HearthUiPlugin.this) {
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

    private boolean applyLanguageIfNeeded(boolean force, boolean notifyControllers) {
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

        publishI18nData();
        publishClockData(true);

        if (notifyControllers && controllersAttached) {
            modalOverlay.configure(HearthPalette.OPT_FOLLOW_KS, this.i18n);
            agenda.configure(this.i18n, System.currentTimeMillis());
        }
        return true;
    }

    private void publishI18nData() {
        if (host == null || i18n == null) return;
        try {
            host.publishCardData(CARD_DATA_I18N, i18n.cardDataMap());
        } catch (UnsupportedOperationException | IllegalStateException ignored) {}
    }

    private void updateCardState(Map<?, ?> data) {
        if (data == null) return;
        cardStateSupported = true;

        boolean nextClockShown = resolveCardCount(data, CARD_KEY_CLOCK_WEATHER, "shown") > 0;
        boolean clockBecameVisible = nextClockShown && !clockCardShown;
        clockCardShown = nextClockShown;
        if (clockBecameVisible) {
            publishClockData(true);
        }

        boolean nextAgendaPlaced = resolveCardCount(data, CARD_KEY_AGENDA, "placed") > 0;
        boolean nextAgendaShown = resolveCardCount(data, CARD_KEY_AGENDA, "shown") > 0;
        boolean agendaBecameVisible = nextAgendaShown && !agendaCardShown;
        agendaCardPlaced = nextAgendaPlaced;
        agendaCardShown = nextAgendaShown;
        if (agendaBecameVisible && controllersAttached) {
            agenda.maybeRefresh(System.currentTimeMillis());
        }
    }

    private static int resolveCardCount(Map<?, ?> data, String cardKey, String field) {
        Object cardsObj = data.get("cards");
        if (cardsObj instanceof Map) {
            Object entryObj = ((Map<?, ?>) cardsObj).get(cardKey);
            if (entryObj instanceof Map) {
                Object val = ((Map<?, ?>) entryObj).get(field);
                return val instanceof Number ? ((Number) val).intValue() : 0;
            }
            return 0;
        }
        Object val = data.get(field);
        return val instanceof Number ? ((Number) val).intValue() : 0;
    }

    private void publishClockData(boolean force) {
        if (host == null) return;
        if (!force && cardStateSupported && !clockCardShown) return;
        Locale loc = i18n != null ? i18n.locale() : HearthI18n.defaultDisplayLocale();
        Map<String, Object> next = buildClockCardData(System.currentTimeMillis(), loc);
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
        DateFormat localeTimeSecFmt = DateFormat.getTimeInstance(DateFormat.MEDIUM, loc);
        SimpleDateFormat fmt24 = new SimpleDateFormat("HH:mm", loc);
        SimpleDateFormat fmt24Sec = new SimpleDateFormat("HH:mm:ss", loc);
        SimpleDateFormat fmt12 = new SimpleDateFormat("h:mm a", loc);
        SimpleDateFormat fmt12Sec = new SimpleDateFormat("h:mm:ss a", loc);
        SimpleDateFormat dateShortFmt = new SimpleDateFormat("EEE d MMM", loc);
        SimpleDateFormat dateFullFmt = new SimpleDateFormat("EEEE d MMMM", loc);

        Map<String, Object> out = new HashMap<>();
        out.put("time", localeTimeFmt.format(now));
        out.put("timeSec", localeTimeSecFmt.format(now));
        out.put("time24", fmt24.format(now));
        out.put("time24Sec", fmt24Sec.format(now));
        out.put("time12", fmt12.format(now));
        out.put("time12Sec", fmt12Sec.format(now));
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
            modalOverlay.setCompactDevice(detected);
        }
        applyLanguageIfNeeded(false, true);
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
        } else if (argsObj instanceof Object[]) {
            Object[] arr = (Object[]) argsObj;
            if (index >= 0 && index < arr.length && arr[index] != null) {
                return String.valueOf(arr[index]);
            }
        }
        Object direct = arguments.get(String.valueOf(index));
        if (direct != null) return String.valueOf(direct);
        return fallback;
    }
}
