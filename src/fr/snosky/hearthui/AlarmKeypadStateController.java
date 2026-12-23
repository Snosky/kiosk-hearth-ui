// SPDX-License-Identifier: Apache-2.0
package fr.snosky.hearthui;

import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import me.jxl.kiosk.plugins.PluginHost;

/**
 * Manages in-memory PIN buffers and actions for inline {@code hearth-alarm-keypad} cards.
 *
 * <p>The raw PIN is never published to card data; only a masked dot string, length, busy flag,
 * and error message are emitted under {@code data.keypad.<entity_id>}.
 */
final class AlarmKeypadStateController {
    static final String CARD_DATA_KEY = "keypad";
    static final int MAX_PIN_LENGTH = 12;
    static final long INACTIVITY_TIMEOUT_MS = 30L * 1000L;

    static final class PinState {
        String pin = "";
        boolean busy;
        String error = "";
        long lastUpdatedMs;
    }

    private final Map<String, PinState> states = new HashMap<>();
    private String activeEntityId = "";
    private PluginHost host;
    private HearthI18n i18n;
    private Map<String, Object> lastPublished;

    synchronized void attach(PluginHost host, HearthI18n i18n) {
        this.host = host;
        this.i18n = i18n;
        this.states.clear();
        this.lastPublished = null;
        publish(true);
    }

    synchronized void configure(HearthI18n i18n) {
        this.i18n = i18n;
    }

    synchronized void detach() {
        this.host = null;
        this.states.clear();
        this.lastPublished = null;
    }

    synchronized boolean hasActiveBuffer() {
        for (PinState st : states.values()) {
            if (!st.pin.isEmpty() || !st.error.isEmpty()) return true;
        }
        return false;
    }

    synchronized void tick(long nowMs) {
        if (states.isEmpty()) return;
        boolean changed = false;
        Iterator<Map.Entry<String, PinState>> it = states.entrySet().iterator();
        while (it.hasNext()) {
            PinState st = it.next().getValue();
            if (!st.busy && (!st.pin.isEmpty() || !st.error.isEmpty())
                && st.lastUpdatedMs > 0L
                && (nowMs - st.lastUpdatedMs) >= INACTIVITY_TIMEOUT_MS) {
                st.pin = "";
                st.error = "";
                st.lastUpdatedMs = 0L;
                changed = true;
            }
        }
        if (changed) publish(false);
    }

    synchronized void handleAction(String entityId, String action, String value, long nowMs) {
        if (entityId == null || action == null) return;
        String eid = entityId.trim();
        String act = action.trim().toLowerCase();
        String val = value == null ? "" : value.trim();

        if ("pause".equals(act)) {
            if (host != null && VoiceSkinController.isValidEntityId(eid)) {
                HaServiceClient.toggleEntity(host, eid, null);
            }
            return;
        }

        if (!VoiceSkinController.isValidEntityId(eid)) return;
        this.activeEntityId = eid;
        PinState st = stateFor(eid);
        if (st.busy) return;

        if ("digit".equals(act)) {
            if (val.length() == 1 && Character.isDigit(val.charAt(0)) && st.pin.length() < MAX_PIN_LENGTH) {
                st.pin += val;
                st.error = "";
                st.lastUpdatedMs = nowMs;
                publish(false);
            }
        } else if ("backspace".equals(act)) {
            if (!st.pin.isEmpty()) {
                st.pin = st.pin.substring(0, st.pin.length() - 1);
                st.error = "";
                st.lastUpdatedMs = nowMs;
                publish(false);
            }
        } else if ("clear".equals(act)) {
            st.pin = "";
            st.error = "";
            st.lastUpdatedMs = 0L;
            publish(false);
        } else if ("submit".equals(act) || "disarm".equals(act)) {
            submitDisarm(eid, st, nowMs);
        } else if ("arm".equals(act)) {
            submitArm(eid, st, val, nowMs);
        }
    }

    private void submitDisarm(final String entityId, final PinState st, long nowMs) {
        if (host == null) return;
        final String code = st.pin;
        st.pin = "";
        st.error = "";
        st.busy = true;
        st.lastUpdatedMs = nowMs;
        publish(false);

        Map<String, Object> data = code.isEmpty()
            ? Collections.<String, Object>emptyMap()
            : Collections.<String, Object>singletonMap("code", code);

        HaServiceClient.callService(host, "alarm_control_panel", "alarm_disarm", data, entityId, (ok, res, err) -> {
            synchronized (AlarmKeypadStateController.this) {
                if (host == null) return;
                st.busy = false;
                st.lastUpdatedMs = System.currentTimeMillis();
                if (!ok) {
                    st.error = (err != null && !err.trim().isEmpty())
                        ? err.trim()
                        : (i18n != null ? i18n.get("common.unavailable", "Unavailable") : "Unavailable");
                }
                publish(false);
            }
        });
    }

    private void submitArm(final String entityId, final PinState st, String mode, long nowMs) {
        if (host == null) return;
        String service = armServiceForMode(mode);
        if (service == null) return;

        final String code = st.pin;
        st.pin = "";
        st.error = "";
        st.busy = true;
        st.lastUpdatedMs = nowMs;
        publish(false);

        Map<String, Object> data = code.isEmpty()
            ? Collections.<String, Object>emptyMap()
            : Collections.<String, Object>singletonMap("code", code);

        HaServiceClient.callService(host, "alarm_control_panel", service, data, entityId, (ok, res, err) -> {
            synchronized (AlarmKeypadStateController.this) {
                if (host == null) return;
                st.busy = false;
                st.lastUpdatedMs = System.currentTimeMillis();
                if (!ok) {
                    st.error = (err != null && !err.trim().isEmpty())
                        ? err.trim()
                        : (i18n != null ? i18n.get("common.unavailable", "Unavailable") : "Unavailable");
                }
                publish(false);
            }
        });
    }

    static String armServiceForMode(String mode) {
        if (mode == null) return null;
        String m = mode.trim().toLowerCase();
        if ("home".equals(m) || "armed_home".equals(m)) return "alarm_arm_home";
        if ("night".equals(m) || "armed_night".equals(m)) return "alarm_arm_night";
        if ("away".equals(m) || "armed_away".equals(m)) return "alarm_arm_away";
        if ("vacation".equals(m) || "armed_vacation".equals(m)) return "alarm_arm_vacation";
        return null;
    }

    static String maskPin(String pin) {
        if (pin == null || pin.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(pin.length());
        for (int i = 0; i < pin.length(); i++) {
            sb.append('\u2022');
        }
        return sb.toString();
    }

    Map<String, Object> buildSnapshot() {
        Map<String, Object> out = new HashMap<>();
        String active = activeEntityId == null ? "" : activeEntityId;
        PinState activeState = states.get(active);
        out.put("entity", active);
        out.put("masked", activeState != null ? maskPin(activeState.pin) : "");
        out.put("len", activeState != null ? activeState.pin.length() : 0);
        out.put("busy", activeState != null && activeState.busy);
        out.put("error", activeState != null && activeState.error != null ? activeState.error : "");
        for (Map.Entry<String, PinState> entry : states.entrySet()) {
            PinState st = entry.getValue();
            Map<String, Object> row = new HashMap<>();
            row.put("masked", maskPin(st.pin));
            row.put("len", st.pin.length());
            row.put("busy", st.busy);
            row.put("error", st.error == null ? "" : st.error);
            out.put(entry.getKey(), row);
        }
        return out;
    }

    private PinState stateFor(String entityId) {
        PinState st = states.get(entityId);
        if (st == null) {
            st = new PinState();
            states.put(entityId, st);
        }
        return st;
    }

    private void publish(boolean force) {
        if (host == null) return;
        Map<String, Object> snapshot = buildSnapshot();
        if (!force && snapshot.equals(lastPublished)) return;
        lastPublished = snapshot;
        try {
            host.publishCardData(CARD_DATA_KEY, snapshot);
        } catch (UnsupportedOperationException | IllegalStateException | IllegalArgumentException ignored) {}
    }
}
