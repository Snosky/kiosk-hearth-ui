// SPDX-License-Identifier: Apache-2.0
package fr.snosky.hearthui;

import android.content.Context;
import android.graphics.Typeface;
import android.view.View;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import me.jxl.kiosk.plugins.KsTheme;
import me.jxl.kiosk.plugins.OverlayFactory;
import me.jxl.kiosk.plugins.OverlaySpec;
import me.jxl.kiosk.plugins.PluginHost;

/**
 * Manages Hearth UI native interactive modal overlays:
 * <ul>
 *   <li>{@code openDropdown/<entity_id>} — {@link DropdownSheetView}</li>
 *   <li>{@code openAlarmKeypad/<alarm_entity>/<pause_entity>/<openings_entity>} — {@link AlarmKeypadView}</li>
 *   <li>{@code openClimate/<climate_entity>/<window_entity>} — {@link ClimateSheetView}</li>
 * </ul>
 */
final class ModalOverlayController {
    static final String OVERLAY_KEY = "hearth_modal";
    static final String DISCOVER_SUB_KEY = "modal_discover";

    private enum ActiveModal {
        NONE, DROPDOWN, ALARM, CLIMATE
    }

    private PluginHost host;
    private boolean compactDevice;
    private String paletteOption = HearthPalette.OPT_WALNUT_HONEY;
    private HearthI18n i18n;
    private Typeface cachedTypeface;
    private boolean typefaceLoaded;

    private ActiveModal activeModal = ActiveModal.NONE;
    private final Set<String> subscribedEntities = new HashSet<>();

    // Pending one-shot entity discovery via render_template
    private int discoveryGeneration;
    private String pendingDiscoveryAction = "";
    private String[] pendingDiscoveryDomains;
    private DiscoveredEntityHandler pendingDiscoveryHandler;

    // Dropdown state
    private String dropdownEntityId = "";
    private String dropdownTitle = "";
    private String dropdownSelected = "";
    private List<String> dropdownOptions = new ArrayList<>();
    private volatile DropdownSheetView activeDropdownView;

    // Alarm keypad state
    private String alarmEntityId = "";
    private String alarmPauseEntityId = "";
    private final List<String> alarmOpeningEntityIds = new ArrayList<>();
    private final Map<String, Boolean> alarmOpeningStates = new HashMap<>();
    private final Map<String, String> alarmOpeningLabels = new HashMap<>();
    private List<String> alarmOpenSensorLabels = Collections.emptyList();
    private String alarmState = "disarmed";
    private boolean alarmPauseOn;
    private boolean alarmOpeningsOpen;
    private int alarmDelaySec = 30;
    private long alarmStateChangedMs = -1L;
    private int alarmCountdownSec = -1;
    private float alarmCountdownPct;
    private String alarmTriggerLabel = "";
    private boolean alarmDisarmRequested;
    private volatile AlarmKeypadView activeAlarmView;

    // Climate state
    private String climateEntityId = "";
    private String climateWindowEntityId = "";
    private String climateFriendlyName = "Thermostat";
    private double climateCurrentTemp = Double.NaN;
    private double climateTargetTemp = 19.0;
    private double climateMinTemp = 7.0;
    private double climateMaxTemp = 28.0;
    private double climateTempStep = 0.5;
    private String climateHvacMode = "heat";
    private String climateHvacAction = "";
    private List<String> climateHvacModes = new ArrayList<>(Arrays.asList("heat", "off"));
    private boolean climateWindowOpen;
    private volatile ClimateSheetView activeClimateView;

    synchronized void attach(PluginHost host, String paletteOption, boolean compactDevice, HearthI18n i18n) {
        this.host = host;
        this.paletteOption = paletteOption == null ? HearthPalette.OPT_WALNUT_HONEY : paletteOption;
        this.compactDevice = compactDevice;
        this.i18n = i18n;
    }

    synchronized void configure(String paletteOption, HearthI18n i18n) {
        this.paletteOption = paletteOption == null ? HearthPalette.OPT_WALNUT_HONEY : paletteOption;
        this.i18n = i18n;
    }

    synchronized void setCompactDevice(boolean compactDevice) {
        this.compactDevice = compactDevice;
    }

    synchronized boolean hasActiveModal() {
        return activeModal != ActiveModal.NONE;
    }

    private interface DiscoveredEntityHandler {
        void onFound(String entityId, Map<?, ?> snapshot);
    }

    synchronized boolean openDropdown(String entityId) {
        if (host == null) return false;
        if (!isValidEntityId(entityId)) {
            discoverFirstEntity(
                new String[] { "input_select", "select" },
                "openDropdown",
                (foundId, snap) -> openDropdownForEntity(foundId, snap)
            );
            return false;
        }
        return openDropdownForEntity(entityId.trim(), null);
    }

    private boolean openDropdownForEntity(String entityId, Map<?, ?> initialSnapshot) {
        if (host == null || !isValidEntityId(entityId)) return false;
        closeInternal(false);
        activeModal = ActiveModal.DROPDOWN;
        dropdownEntityId = entityId.trim();
        dropdownTitle = prettifyEntityId(dropdownEntityId);
        dropdownSelected = "";
        dropdownOptions = new ArrayList<>();
        if (initialSnapshot != null) {
            applyDropdownSnapshot(initialSnapshot);
        }

        subscribeAndFetch(dropdownEntityId);
        return showOverlay(new DropdownFactory(), true, "openDropdown(" + dropdownEntityId + ")");
    }

    synchronized boolean openAlarmKeypad(String alarmEntity, String pauseEntity, String openingsSpec) {
        if (host == null) return false;
        final String cleanPause = isValidEntityId(pauseEntity) ? pauseEntity.trim() : "";
        final List<String> cleanOpenings = parseEntityIdList(openingsSpec);
        if (!isValidEntityId(alarmEntity)) {
            discoverFirstEntity(
                new String[] { "alarm_control_panel" },
                "openAlarmKeypad",
                (foundId, snap) -> openAlarmKeypadForEntity(foundId, cleanPause, cleanOpenings, snap)
            );
            return false;
        }
        return openAlarmKeypadForEntity(alarmEntity.trim(), cleanPause, cleanOpenings, null);
    }

    private boolean openAlarmKeypadForEntity(
        String alarmEntity,
        String pauseEntity,
        List<String> openingEntities,
        Map<?, ?> initialSnapshot
    ) {
        if (host == null || !isValidEntityId(alarmEntity)) return false;
        closeInternal(false);
        activeModal = ActiveModal.ALARM;
        alarmEntityId = alarmEntity.trim();
        alarmPauseEntityId = pauseEntity;
        alarmOpeningEntityIds.clear();
        alarmOpeningStates.clear();
        alarmOpeningLabels.clear();
        if (openingEntities != null) {
            for (String oid : openingEntities) {
                alarmOpeningEntityIds.add(oid);
                alarmOpeningStates.put(oid, Boolean.FALSE);
                alarmOpeningLabels.put(oid, prettifyEntityId(oid));
            }
        }
        alarmOpenSensorLabels = Collections.emptyList();
        alarmState = "disarmed";
        alarmPauseOn = false;
        alarmOpeningsOpen = false;
        alarmDelaySec = 30;
        alarmStateChangedMs = -1L;
        alarmCountdownSec = -1;
        alarmCountdownPct = 0f;
        alarmTriggerLabel = "";
        alarmDisarmRequested = false;
        if (initialSnapshot != null) {
            applyAlarmEntitySnapshot(alarmEntityId, initialSnapshot);
        }

        subscribeAndFetch(alarmEntityId);
        if (!alarmPauseEntityId.isEmpty()) subscribeAndFetch(alarmPauseEntityId);
        for (String oid : alarmOpeningEntityIds) {
            subscribeAndFetch(oid);
        }
        return showOverlay(
            new AlarmFactory(!alarmPauseEntityId.isEmpty(), !alarmOpeningEntityIds.isEmpty()),
            true,
            "openAlarmKeypad(" + alarmEntityId + ")"
        );
    }

    synchronized boolean openClimate(String climateEntity, String windowEntity) {
        if (host == null) return false;
        final String cleanWindow = isValidEntityId(windowEntity) ? windowEntity.trim() : "";
        if (!isValidEntityId(climateEntity)) {
            discoverFirstEntity(
                new String[] { "climate" },
                "openClimate",
                (foundId, snap) -> openClimateForEntity(foundId, cleanWindow, snap)
            );
            return false;
        }
        return openClimateForEntity(climateEntity.trim(), cleanWindow, null);
    }

    private boolean openClimateForEntity(String climateEntity, String windowEntity, Map<?, ?> initialSnapshot) {
        if (host == null || !isValidEntityId(climateEntity)) return false;
        closeInternal(false);
        activeModal = ActiveModal.CLIMATE;
        climateEntityId = climateEntity.trim();
        climateWindowEntityId = windowEntity;
        climateFriendlyName = prettifyEntityId(climateEntityId);
        climateCurrentTemp = Double.NaN;
        climateTargetTemp = 19.0;
        climateMinTemp = 7.0;
        climateMaxTemp = 28.0;
        climateTempStep = 0.5;
        climateHvacMode = "heat";
        climateHvacAction = "";
        climateHvacModes = new ArrayList<>(Arrays.asList("heat", "off"));
        climateWindowOpen = false;
        if (initialSnapshot != null) {
            applyClimateEntitySnapshot(climateEntityId, initialSnapshot);
        }

        subscribeAndFetch(climateEntityId);
        if (!climateWindowEntityId.isEmpty()) subscribeAndFetch(climateWindowEntityId);
        return showOverlay(new ClimateFactory(), true, "openClimate(" + climateEntityId + ")");
    }

    private void discoverFirstEntity(
        final String[] domains,
        final String actionLabel,
        final DiscoveredEntityHandler handler
    ) {
        PluginHost h = this.host;
        if (h == null || domains == null || domains.length == 0 || handler == null) return;

        final int reqGen = ++discoveryGeneration;
        pendingDiscoveryAction = actionLabel;
        pendingDiscoveryDomains = domains;
        pendingDiscoveryHandler = handler;

        try {
            h.haUnsubscribe(DISCOVER_SUB_KEY);
        } catch (UnsupportedOperationException | IllegalStateException ignored) {}

        String template = buildDiscoveryTemplate(domains);
        HaServiceClient.subscribeRenderTemplate(h, DISCOVER_SUB_KEY, template, (ok, data, error) -> {
            synchronized (ModalOverlayController.this) {
                if (host == null || reqGen != discoveryGeneration) return;
                if (!ok) {
                    clearPendingDiscovery(false);
                    String msg = actionLabel + ": could not discover entity (" + error + ")";
                    safeLog(msg);
                    safeStatus(msg, true);
                }
            }
        });
    }

    synchronized void onDiscoverySubscriptionEvent(Map<String, Object> payload) {
        if (host == null || pendingDiscoveryHandler == null || payload == null) return;
        Object typeObj = payload.get("type");
        if ("ended".equals(typeObj)) {
            String action = pendingDiscoveryAction;
            clearPendingDiscovery(false);
            String msg = action + ": entity discovery ended";
            safeLog(msg);
            safeStatus(msg, true);
            return;
        }
        if (!"event".equals(typeObj)) return;

        DiscoveredEntityHandler handler = pendingDiscoveryHandler;
        String[] domains = pendingDiscoveryDomains;
        String action = pendingDiscoveryAction;
        clearPendingDiscovery(true);

        String foundId = extractTemplateResult(payload.get("event"));
        if (isValidEntityId(foundId) && matchingDomainIndex(foundId, domains) >= 0) {
            handler.onFound(foundId, null);
        } else {
            String msg = action + ": no matching Home Assistant entity found";
            safeLog(msg);
            safeStatus(msg, true);
        }
    }

    private void clearPendingDiscovery(boolean unsubscribe) {
        pendingDiscoveryAction = "";
        pendingDiscoveryDomains = null;
        pendingDiscoveryHandler = null;
        if (unsubscribe && host != null) {
            try {
                host.haUnsubscribe(DISCOVER_SUB_KEY);
            } catch (UnsupportedOperationException | IllegalStateException ignored) {}
        }
    }

    static String buildDiscoveryTemplate(String[] domains) {
        StringBuilder itemsExpr = new StringBuilder();
        for (int i = 0; i < domains.length; i++) {
            if (i > 0) itemsExpr.append(" + ");
            itemsExpr.append("(states.").append(domains[i]).append(" | list)");
        }
        return "{% set all = " + itemsExpr
            + " %}{% set avail = all | rejectattr('state','in',['unavailable','unknown']) | map(attribute='entity_id') | list %}"
            + "{{ avail[0] if avail else (all | map(attribute='entity_id') | list | first | default('')) }}";
    }

    private static String extractTemplateResult(Object eventObj) {
        if (eventObj instanceof Map) {
            Object res = ((Map<?, ?>) eventObj).get("result");
            if (res instanceof String) return ((String) res).trim();
        } else if (eventObj instanceof String) {
            return ((String) eventObj).trim();
        }
        return "";
    }

    private static int matchingDomainIndex(String entityId, String[] domains) {
        if (!isValidEntityId(entityId)) return -1;
        for (int i = 0; i < domains.length; i++) {
            if (entityId.startsWith(domains[i] + ".")) return i;
        }
        return -1;
    }

    private void safeLog(String message) {
        if (host == null) return;
        try {
            host.log(message);
        } catch (Throwable ignored) {}
    }

    private void safeStatus(String message, boolean error) {
        if (host == null) return;
        try {
            host.status(message, error);
        } catch (Throwable ignored) {}
    }

    synchronized void close() {
        clearPendingDiscovery(true);
        closeInternal(true);
    }

    synchronized void tick(long nowMs) {
        if (host == null || activeModal != ActiveModal.ALARM) return;
        if (("pending".equals(alarmState) || "arming".equals(alarmState)) && alarmStateChangedMs > 0L) {
            int prevSec = alarmCountdownSec;
            recomputeAlarmCountdown(nowMs);
            if (alarmCountdownSec != prevSec) {
                pushAlarmStateToView();
            }
        }
    }

    synchronized void onEntityEvent(String entityId, Map<String, Object> payload) {
        if (host == null || entityId == null || !subscribedEntities.contains(entityId)) return;
        applyEntitySnapshot(entityId, payload);
    }

    synchronized void onOverlayClosed(Map<String, Object> payload) {
        if (payload != null && OVERLAY_KEY.equals(payload.get("key"))) {
            closeInternal(false);
        }
    }

    private void closeInternal(boolean hideOverlay) {
        activeModal = ActiveModal.NONE;
        if (host != null) {
            for (String eid : subscribedEntities) {
                try {
                    host.unsubscribe("ha.entity." + eid);
                } catch (IllegalArgumentException | UnsupportedOperationException | IllegalStateException ignored) {}
            }
            if (hideOverlay) {
                try {
                    host.hideOverlay(OVERLAY_KEY);
                } catch (UnsupportedOperationException | IllegalStateException ignored) {}
            }
        }
        subscribedEntities.clear();
        activeDropdownView = null;
        activeAlarmView = null;
        activeClimateView = null;
    }

    private void subscribeAndFetch(String entityId) {
        if (host == null || !isValidEntityId(entityId)) return;
        subscribedEntities.add(entityId);
        try {
            host.subscribe("ha.entity." + entityId);
        } catch (IllegalArgumentException | UnsupportedOperationException | IllegalStateException ignored) {}
        HaServiceClient.readEntity(host, entityId, (ok, snap, error) -> {
            synchronized (ModalOverlayController.this) {
                if (host == null || !ok || !(snap instanceof Map) || !subscribedEntities.contains(entityId)) return;
                applyEntitySnapshot(entityId, (Map<?, ?>) snap);
            }
        });
    }

    private void applyEntitySnapshot(String entityId, Map<?, ?> snap) {
        if (activeModal == ActiveModal.DROPDOWN && entityId.equals(dropdownEntityId)) {
            applyDropdownSnapshot(snap);
        } else if (activeModal == ActiveModal.ALARM) {
            applyAlarmEntitySnapshot(entityId, snap);
        } else if (activeModal == ActiveModal.CLIMATE) {
            applyClimateEntitySnapshot(entityId, snap);
        }
    }

    private void applyDropdownSnapshot(Map<?, ?> snap) {
        Object st = snap.get("state");
        if (st instanceof String) {
            dropdownSelected = (String) st;
        }
        Object attrsObj = snap.get("attributes");
        if (attrsObj instanceof Map) {
            Map<?, ?> attrs = (Map<?, ?>) attrsObj;
            if (attrs.get("friendly_name") instanceof String) {
                dropdownTitle = (String) attrs.get("friendly_name");
            }
            Object optsObj = attrs.get("options");
            if (optsObj instanceof List) {
                List<String> nextOpts = new ArrayList<>();
                for (Object item : (List<?>) optsObj) {
                    if (item != null) nextOpts.add(String.valueOf(item));
                }
                dropdownOptions = nextOpts;
            }
        }
        DropdownSheetView view = activeDropdownView;
        if (view != null) {
            final String t = dropdownTitle;
            final String sel = dropdownSelected;
            final List<String> opts = new ArrayList<>(dropdownOptions);
            view.post(() -> view.updateData(t, sel, opts));
        }
    }

    private void applyAlarmEntitySnapshot(String entityId, Map<?, ?> snap) {
        String state = snap.get("state") instanceof String ? (String) snap.get("state") : "";
        if (entityId.equals(alarmEntityId) && !state.isEmpty()) {
            alarmState = state;
            if (alarmDisarmRequested && "disarmed".equals(state)) {
                alarmDisarmRequested = false;
                closeInternal(true);
                return;
            }
            Map<?, ?> attrs = snap.get("attributes") instanceof Map ? (Map<?, ?>) snap.get("attributes") : null;
            if (attrs != null) {
                Object delayObj = attrs.get("delay");
                if (delayObj instanceof Number && ((Number) delayObj).intValue() > 0) {
                    alarmDelaySec = ((Number) delayObj).intValue();
                }
                alarmTriggerLabel = extractTriggerLabel(attrs.get("open_sensors"));
            }
            if ("pending".equals(state) || "arming".equals(state)) {
                Object rawChanged = snap.get("lastChanged");
                if (!(rawChanged instanceof String)) {
                    rawChanged = snap.get("last_changed");
                }
                long changed = rawChanged instanceof String
                    ? HaServiceClient.parseIsoEpochMs((String) rawChanged)
                    : -1L;
                alarmStateChangedMs = changed > 0L ? changed : System.currentTimeMillis();
                recomputeAlarmCountdown(System.currentTimeMillis());
            } else {
                alarmStateChangedMs = -1L;
                alarmCountdownSec = -1;
                alarmCountdownPct = 0f;
            }
        } else if (entityId.equals(alarmPauseEntityId)) {
            alarmPauseOn = "on".equalsIgnoreCase(state);
        } else if (alarmOpeningStates.containsKey(entityId)) {
            alarmOpeningStates.put(entityId, "on".equalsIgnoreCase(state));
            Map<?, ?> attrs = snap.get("attributes") instanceof Map ? (Map<?, ?>) snap.get("attributes") : null;
            if (attrs != null && attrs.get("friendly_name") instanceof String) {
                String friendly = ((String) attrs.get("friendly_name")).trim();
                if (!friendly.isEmpty()) {
                    alarmOpeningLabels.put(entityId, friendly);
                }
            }
            recomputeOpeningsSummary();
        }
        pushAlarmStateToView();
    }

    private void recomputeOpeningsSummary() {
        List<String> openLabels = new ArrayList<>();
        for (String oid : alarmOpeningEntityIds) {
            if (Boolean.TRUE.equals(alarmOpeningStates.get(oid))) {
                String label = alarmOpeningLabels.get(oid);
                openLabels.add(label != null && !label.isEmpty() ? label : prettifyEntityId(oid));
            }
        }
        alarmOpenSensorLabels = openLabels;
        alarmOpeningsOpen = !openLabels.isEmpty();
    }

    /** Exposed for unit tests. */
    synchronized List<String> currentAlarmOpenSensorLabels() {
        return new ArrayList<>(alarmOpenSensorLabels);
    }

    private void recomputeAlarmCountdown(long nowMs) {
        if (alarmStateChangedMs <= 0L || alarmDelaySec <= 0) {
            alarmCountdownSec = -1;
            alarmCountdownPct = 0f;
            return;
        }
        double elapsedSec = Math.max(0.0, (nowMs - alarmStateChangedMs) / 1000.0);
        double rem = Math.max(0.0, alarmDelaySec - elapsedSec);
        alarmCountdownSec = (int) Math.ceil(rem);
        alarmCountdownPct = (float) Math.max(0.0, Math.min(100.0, (rem / alarmDelaySec) * 100.0));
    }

    private String extractTriggerLabel(Object openSensorsAttr) {
        if (!(openSensorsAttr instanceof Map)) return "";
        Map<?, ?> map = (Map<?, ?>) openSensorsAttr;
        if (map.isEmpty()) return "";
        List<String> names = new ArrayList<>();
        for (Object key : map.keySet()) {
            if (key instanceof String) {
                names.add(prettifyEntityId((String) key));
            }
        }
        if (names.isEmpty()) return "";
        String prefix = i18n != null ? i18n.get("cards.alarm_triggered_prefix", "TRIGGERED: ") : "TRIGGERED: ";
        StringBuilder sb = new StringBuilder(prefix);
        for (int i = 0; i < names.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(names.get(i));
        }
        return sb.toString();
    }

    private void pushAlarmStateToView() {
        AlarmKeypadView view = activeAlarmView;
        if (view != null) {
            final String st = alarmState;
            final boolean pOn = alarmPauseOn;
            final boolean opOpen = alarmOpeningsOpen;
            final List<String> openLabels = new ArrayList<>(alarmOpenSensorLabels);
            final int cdSec = alarmCountdownSec;
            final float cdPct = alarmCountdownPct;
            final String trig = alarmTriggerLabel;
            view.post(() -> view.updateAlarmState(st, pOn, opOpen, openLabels, cdSec, cdPct, trig));
        }
    }

    private void applyClimateEntitySnapshot(String entityId, Map<?, ?> snap) {
        String state = snap.get("state") instanceof String ? ((String) snap.get("state")).trim() : "";
        if (entityId.equals(climateEntityId)) {
            if (!state.isEmpty()) climateHvacMode = state;
            Map<?, ?> attrs = snap.get("attributes") instanceof Map ? (Map<?, ?>) snap.get("attributes") : null;
            if (attrs != null) {
                if (attrs.get("friendly_name") instanceof String && !((String) attrs.get("friendly_name")).trim().isEmpty()) {
                    climateFriendlyName = ((String) attrs.get("friendly_name")).trim();
                }
                Double cur = toDouble(attrs.get("current_temperature"));
                if (cur != null) climateCurrentTemp = cur;
                Double tgt = toDouble(attrs.get("temperature"));
                if (tgt != null) climateTargetTemp = tgt;
                Double minT = toDouble(attrs.get("min_temp"));
                if (minT != null) climateMinTemp = minT;
                Double maxT = toDouble(attrs.get("max_temp"));
                if (maxT != null) climateMaxTemp = maxT;
                Double stepT = toDouble(attrs.get("target_temp_step"));
                if (stepT != null && stepT >= 0.1 && stepT <= 2.0) climateTempStep = stepT;
                if (attrs.get("hvac_action") instanceof String) {
                    climateHvacAction = (String) attrs.get("hvac_action");
                }
                if (attrs.get("hvac_modes") instanceof List) {
                    List<String> parsedModes = new ArrayList<>();
                    for (Object m : (List<?>) attrs.get("hvac_modes")) {
                        if (m != null) parsedModes.add(String.valueOf(m));
                    }
                    if (!parsedModes.isEmpty()) climateHvacModes = parsedModes;
                }
            }
        } else if (entityId.equals(climateWindowEntityId)) {
            climateWindowOpen = "on".equalsIgnoreCase(state);
        }
        ClimateSheetView view = activeClimateView;
        if (view != null) {
            final String fn = climateFriendlyName;
            final double cur = climateCurrentTemp;
            final double tgt = climateTargetTemp;
            final double minT = climateMinTemp;
            final double maxT = climateMaxTemp;
            final double stepT = climateTempStep;
            final String mode = climateHvacMode;
            final String act = climateHvacAction;
            final List<String> modes = new ArrayList<>(climateHvacModes);
            final boolean wOpen = climateWindowOpen;
            view.post(() -> view.updateState(fn, cur, tgt, minT, maxT, stepT, mode, act, modes, wOpen));
        }
    }

    private boolean showOverlay(OverlayFactory factory, boolean closeOnBack, String label) {
        if (host == null) return false;
        OverlaySpec spec = OverlaySpec.fullScreen().touchable(true).closeOnBack(closeOnBack);
        try {
            spec.layer(OverlaySpec.LAYER_VIEWS);
        } catch (LinkageError ignored) {}
        try {
            spec.enter(OverlaySpec.FADE).exit(OverlaySpec.FADE).transitionDuration(180);
        } catch (LinkageError ignored) {}
        try {
            host.showOverlay(OVERLAY_KEY, spec, factory);
            safeLog("showOverlay requested: " + label);
            safeStatus("", false);
            return true;
        } catch (Throwable error) {
            String msg = "showOverlay failed (" + label + "): " + error.getClass().getSimpleName() + ": " + error.getMessage();
            safeLog(msg);
            safeStatus(msg, true);
            closeInternal(false);
            return false;
        }
    }

    private Typeface loadCustomTypeface() {
        if (typefaceLoaded) return cachedTypeface;
        typefaceLoaded = true;
        if (host == null) return null;
        try {
            String path = host.assetPath("fonts/PlusJakartaSans.ttf");
            if (path != null && !path.isEmpty() && new File(path).isFile()) {
                cachedTypeface = Typeface.createFromFile(path);
            }
        } catch (Throwable ignored) {}
        return cachedTypeface;
    }

    private static Double toDouble(Object raw) {
        if (raw instanceof Number) return ((Number) raw).doubleValue();
        if (raw instanceof String) {
            try {
                return Double.parseDouble(((String) raw).trim());
            } catch (NumberFormatException ignored) {}
        }
        return null;
    }

    private static List<String> parseEntityIdList(String raw) {
        if (raw == null || raw.trim().isEmpty()) return Collections.emptyList();
        List<String> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String part : raw.split(",")) {
            String trimmed = part.trim();
            if (isValidEntityId(trimmed) && seen.add(trimmed)) {
                out.add(trimmed);
            }
        }
        return out;
    }

    private static boolean isValidEntityId(String entityId) {
        if (entityId == null) return false;
        String trimmed = entityId.trim();
        int dot = trimmed.indexOf('.');
        return dot > 0 && dot < trimmed.length() - 1 && !"_".equals(trimmed);
    }

    private static String prettifyEntityId(String entityId) {
        if (entityId == null) return "";
        int dot = entityId.indexOf('.');
        String base = dot >= 0 ? entityId.substring(dot + 1) : entityId;
        String spaced = base.replace('_', ' ').trim();
        if (spaced.isEmpty()) return entityId;
        return Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1);
    }

    private final class DropdownFactory implements OverlayFactory {
        @Override
        public View create(Context context, KsTheme theme) {
            boolean compact;
            String pal;
            Typeface tf;
            HearthI18n loc;
            String t;
            String sel;
            List<String> opts;
            synchronized (ModalOverlayController.this) {
                compact = compactDevice;
                pal = paletteOption;
                tf = loadCustomTypeface();
                loc = i18n;
                t = dropdownTitle;
                sel = dropdownSelected;
                opts = new ArrayList<>(dropdownOptions);
            }
            DropdownSheetView view = new DropdownSheetView(
                context, theme, compact, pal, tf, loc, t,
                new DropdownSheetView.Listener() {
                    @Override
                    public void onOptionPicked(String option) {
                        synchronized (ModalOverlayController.this) {
                            if (host == null || dropdownEntityId.isEmpty()) return;
                            String domain = dropdownEntityId.startsWith("select.") ? "select" : "input_select";
                            Map<String, Object> data = Collections.singletonMap("option", option);
                            HaServiceClient.callService(host, domain, "select_option", data, dropdownEntityId, null);
                            closeInternal(true);
                        }
                    }

                    @Override
                    public void onDismiss() {
                        close();
                    }
                }
            );
            if (!opts.isEmpty() || !sel.isEmpty()) {
                view.updateData(t, sel, opts);
            }
            activeDropdownView = view;
            return view;
        }

        @Override
        public void onThemeChanged(View view, KsTheme theme) {
            if (view instanceof DropdownSheetView) ((DropdownSheetView) view).onHostThemeChanged(theme);
        }

        @Override
        public void onDestroy(View view) {
            if (activeDropdownView == view) activeDropdownView = null;
        }
    }

    private final class AlarmFactory implements OverlayFactory {
        private final boolean hasPause;
        private final boolean hasOpenings;

        AlarmFactory(boolean hasPause, boolean hasOpenings) {
            this.hasPause = hasPause;
            this.hasOpenings = hasOpenings;
        }

        @Override
        public View create(Context context, KsTheme theme) {
            boolean compact;
            String pal;
            Typeface tf;
            HearthI18n loc;
            String st;
            boolean pOn;
            boolean opOpen;
            List<String> openLabels;
            int cdSec;
            float cdPct;
            String trig;
            synchronized (ModalOverlayController.this) {
                compact = compactDevice;
                pal = paletteOption;
                tf = loadCustomTypeface();
                loc = i18n;
                st = alarmState;
                pOn = alarmPauseOn;
                opOpen = alarmOpeningsOpen;
                openLabels = new ArrayList<>(alarmOpenSensorLabels);
                cdSec = alarmCountdownSec;
                cdPct = alarmCountdownPct;
                trig = alarmTriggerLabel;
            }
            AlarmKeypadView view = new AlarmKeypadView(
                context, theme, compact, pal, tf, loc, hasPause, hasOpenings,
                new AlarmKeypadView.Listener() {
                    @Override
                    public void onSubmitPin(String pin) {
                        synchronized (ModalOverlayController.this) {
                            if (host == null || alarmEntityId.isEmpty()) return;
                            alarmDisarmRequested = true;
                            Map<String, Object> data = Collections.singletonMap("code", pin);
                            HaServiceClient.callService(host, "alarm_control_panel", "alarm_disarm", data, alarmEntityId, (ok, res, err) -> {
                                if (!ok) {
                                    synchronized (ModalOverlayController.this) {
                                        alarmDisarmRequested = false;
                                        AlarmKeypadView cur = activeAlarmView;
                                        if (cur != null) {
                                            final String msg = err == null || err.isEmpty() ? "Error" : err;
                                            cur.post(() -> cur.showError(msg));
                                        }
                                    }
                                }
                            });
                        }
                    }

                    @Override
                    public void onArmMode(String mode) {
                        synchronized (ModalOverlayController.this) {
                            if (host == null || alarmEntityId.isEmpty()) return;
                            String service = "alarm_arm_" + mode;
                            HaServiceClient.callService(host, "alarm_control_panel", service, Collections.emptyMap(), alarmEntityId, null);
                        }
                    }

                    @Override
                    public void onTogglePause() {
                        synchronized (ModalOverlayController.this) {
                            if (host == null || alarmPauseEntityId.isEmpty()) return;
                            String domain = alarmPauseEntityId.startsWith("switch.") ? "switch" : "input_boolean";
                            HaServiceClient.callService(host, domain, "toggle", Collections.emptyMap(), alarmPauseEntityId, null);
                        }
                    }

                    @Override
                    public void onDismiss() {
                        close();
                    }
                }
            );
            view.updateAlarmState(st, pOn, opOpen, openLabels, cdSec, cdPct, trig);
            activeAlarmView = view;
            return view;
        }

        @Override
        public void onThemeChanged(View view, KsTheme theme) {
            if (view instanceof AlarmKeypadView) ((AlarmKeypadView) view).onHostThemeChanged(theme);
        }

        @Override
        public void onDestroy(View view) {
            if (activeAlarmView == view) activeAlarmView = null;
        }
    }

    private final class ClimateFactory implements OverlayFactory {
        @Override
        public View create(Context context, KsTheme theme) {
            boolean compact;
            String pal;
            Typeface tf;
            HearthI18n loc;
            String fn;
            double cur;
            double tgt;
            double minT;
            double maxT;
            double stepT;
            String mode;
            String act;
            List<String> modes;
            boolean wOpen;
            synchronized (ModalOverlayController.this) {
                compact = compactDevice;
                pal = paletteOption;
                tf = loadCustomTypeface();
                loc = i18n;
                fn = climateFriendlyName;
                cur = climateCurrentTemp;
                tgt = climateTargetTemp;
                minT = climateMinTemp;
                maxT = climateMaxTemp;
                stepT = climateTempStep;
                mode = climateHvacMode;
                act = climateHvacAction;
                modes = new ArrayList<>(climateHvacModes);
                wOpen = climateWindowOpen;
            }
            ClimateSheetView view = new ClimateSheetView(
                context, theme, compact, pal, tf, loc,
                new ClimateSheetView.Listener() {
                    @Override
                    public void onSetTemperature(double targetTemp) {
                        synchronized (ModalOverlayController.this) {
                            if (host == null || climateEntityId.isEmpty()) return;
                            climateTargetTemp = targetTemp;
                            Map<String, Object> data = Collections.singletonMap("temperature", targetTemp);
                            HaServiceClient.callService(host, "climate", "set_temperature", data, climateEntityId, null);
                        }
                    }

                    @Override
                    public void onSetHvacMode(String hvacMode) {
                        synchronized (ModalOverlayController.this) {
                            if (host == null || climateEntityId.isEmpty()) return;
                            climateHvacMode = hvacMode;
                            Map<String, Object> data = Collections.singletonMap("hvac_mode", hvacMode);
                            HaServiceClient.callService(host, "climate", "set_hvac_mode", data, climateEntityId, null);
                        }
                    }

                    @Override
                    public void onDismiss() {
                        close();
                    }
                }
            );
            view.updateState(fn, cur, tgt, minT, maxT, stepT, mode, act, modes, wOpen);
            activeClimateView = view;
            return view;
        }

        @Override
        public void onThemeChanged(View view, KsTheme theme) {
            if (view instanceof ClimateSheetView) ((ClimateSheetView) view).onHostThemeChanged(theme);
        }

        @Override
        public void onDestroy(View view) {
            if (activeClimateView == view) activeClimateView = null;
        }
    }
}
