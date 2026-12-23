// SPDX-License-Identifier: Apache-2.0
package fr.snosky.hearthui;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import me.jxl.kiosk.plugins.OverlayFactory;
import me.jxl.kiosk.plugins.OverlaySpec;
import me.jxl.kiosk.plugins.PluginHost;

/** Unit tests for plugin modal commands and overlay key validation. */
public final class ModalOverlayControllerTest {
    private static final class ModalHost implements PluginHost {
        final Set<String> subscriptions = new HashSet<>();
        final List<String> readEntities = new ArrayList<>();
        final Map<String, OverlaySpec> overlays = new HashMap<>();
        final List<String> logs = new ArrayList<>();
        final List<String> statuses = new ArrayList<>();
        final Map<String, Map<String, Object>> activeHaSubscriptions = new HashMap<>();
        final List<String> unsubscribedHaKeys = new ArrayList<>();
        final Map<String, Map<String, Object>> publishedCardData = new HashMap<>();
        int clockPublishCount;
        boolean lastStatusError;

        @Override
        public String assetPath(String relativePath) {
            Path p = Paths.get("assets", relativePath);
            return p.toFile().isFile() ? p.toAbsolutePath().toString() : null;
        }

        @Override
        public void subscribe(String event) {
            subscriptions.add(event);
        }

        @Override
        public void unsubscribe(String event) {
            subscriptions.remove(event);
        }

        @Override
        public void executeCommand(String command, Map<String, Object> arguments, CommandCallback callback) {
            if ("getHaEntityState".equals(command) && arguments != null) {
                Object eid = arguments.get("entityId");
                if (eid instanceof String) {
                    readEntities.add((String) eid);
                }
            }
        }

        @Override
        public void haCall(Map<String, Object> message, CommandCallback callback) {}

        @Override
        public void haSubscribe(String key, Map<String, Object> message, CommandCallback callback) {
            activeHaSubscriptions.put(key, message);
            if (callback != null) {
                callback.onResult(true, Collections.emptyMap(), null);
            }
        }

        @Override
        public void haUnsubscribe(String key) {
            activeHaSubscriptions.remove(key);
            unsubscribedHaKeys.add(key);
        }

        @Override
        public void showOverlay(String key, OverlaySpec spec, OverlayFactory factory) {
            if (key == null || !key.matches("[a-z][a-z0-9_]{0,39}")) {
                throw new IllegalArgumentException("Invalid overlay key: " + key);
            }
            assert spec != null && factory != null;
            overlays.put(key, spec);
        }

        @Override
        public void hideOverlay(String key) {
            overlays.remove(key);
        }

        @Override
        public void publishCardData(String key, Map<String, Object> data) {
            publishedCardData.put(key, data);
            if (HearthUiPlugin.CARD_DATA_CLOCK.equals(key)) {
                clockPublishCount++;
            }
        }

        @Override
        public void showWindow(String title, String message, String buttonLabel) {}

        @Override
        public void hideWindow() {}

        @Override
        public void log(String message) {
            logs.add(message);
        }

        @Override
        public void status(String message, boolean error) {
            statuses.add(message);
            lastStatusError = error;
        }
    }

    public static void main(String[] args) throws Exception {
        testOpenDropdownSubscribesReadsAndShowsValidOverlay();
        testOpenClimateAndAlarmKeypadAndCloseModal();
        testAlarmKeypadMultipleOpeningSensorsAndLabels();
        testClockCardSecondsAndDashboardCardsVisibility();
        testIgnoresMissingOrPlaceholderEntityWhenNoneDiscovered();
        testAutoDiscoversEntityWhenCalledWithoutArgs();
        testAcceptsArrayArgs();
        testOverlayClosedEventClearsSubscriptions();
        System.out.println("ModalOverlayControllerTest passed.");
    }

    private static void testOpenDropdownSubscribesReadsAndShowsValidOverlay() throws Exception {
        ModalHost host = new ModalHost();
        HearthUiPlugin plugin = new HearthUiPlugin();
        plugin.start(host, Collections.emptyMap());
        try {
            Map<String, Object> args = Collections.<String, Object>singletonMap(
                "args",
                Collections.singletonList("input_select.ambiance")
            );
            plugin.execute(HearthUiPlugin.CMD_OPEN_DROPDOWN, args);

            assert host.overlays.containsKey(ModalOverlayController.OVERLAY_KEY)
                : "Expected overlay key " + ModalOverlayController.OVERLAY_KEY;
            assert ModalOverlayController.OVERLAY_KEY.matches("[a-z][a-z0-9_]{0,39}")
                : "Invalid overlay key format: " + ModalOverlayController.OVERLAY_KEY;
            assert host.subscriptions.contains("ha.entity.input_select.ambiance")
                : "Expected ha.entity subscription";
            assert host.readEntities.contains("input_select.ambiance")
                : "Expected getHaEntityState read";
            assert !host.lastStatusError : "Unexpected error status: " + host.statuses;
        } finally {
            plugin.stop();
        }
    }

    private static void testOpenClimateAndAlarmKeypadAndCloseModal() throws Exception {
        ModalHost host = new ModalHost();
        HearthUiPlugin plugin = new HearthUiPlugin();
        plugin.start(host, Collections.emptyMap());
        try {
            plugin.execute(
                HearthUiPlugin.CMD_OPEN_CLIMATE,
                Collections.<String, Object>singletonMap("args", Arrays.asList("climate.living_room", "_"))
            );
            assert host.overlays.containsKey(ModalOverlayController.OVERLAY_KEY);
            assert host.subscriptions.contains("ha.entity.climate.living_room");
            assert host.readEntities.contains("climate.living_room");

            plugin.execute(
                HearthUiPlugin.CMD_OPEN_ALARM_KEYPAD,
                Collections.<String, Object>singletonMap(
                    "args",
                    Arrays.asList("alarm_control_panel.home", "input_boolean.alarm_pause", "binary_sensor.doors")
                )
            );
            assert !host.subscriptions.contains("ha.entity.climate.living_room")
                : "Previous modal subscriptions should be released";
            assert host.subscriptions.contains("ha.entity.alarm_control_panel.home");
            assert host.subscriptions.contains("ha.entity.input_boolean.alarm_pause");
            assert host.subscriptions.contains("ha.entity.binary_sensor.doors");
            assert host.overlays.containsKey(ModalOverlayController.OVERLAY_KEY);

            plugin.execute(HearthUiPlugin.CMD_CLOSE_MODAL, Collections.emptyMap());
            assert !host.overlays.containsKey(ModalOverlayController.OVERLAY_KEY);
            assert !host.subscriptions.contains("ha.entity.alarm_control_panel.home");
        } finally {
            plugin.stop();
        }
    }

    private static void testAlarmKeypadMultipleOpeningSensorsAndLabels() throws Exception {
        ModalHost host = new ModalHost();
        HearthUiPlugin plugin = new HearthUiPlugin();
        plugin.start(host, Collections.emptyMap());
        try {
            plugin.execute(
                HearthUiPlugin.CMD_OPEN_ALARM_KEYPAD,
                Collections.<String, Object>singletonMap(
                    "args",
                    Arrays.asList(
                        "alarm_control_panel.home",
                        "_",
                        "binary_sensor.garage_door,binary_sensor.patio_window,invalid,binary_sensor.garage_door"
                    )
                )
            );
            assert host.subscriptions.contains("ha.entity.binary_sensor.garage_door");
            assert host.subscriptions.contains("ha.entity.binary_sensor.patio_window");
            assert host.readEntities.contains("binary_sensor.garage_door");
            assert host.readEntities.contains("binary_sensor.patio_window");

            Map<String, Object> garageOn = new HashMap<>();
            garageOn.put("state", "on");
            garageOn.put("attributes", Collections.<String, Object>singletonMap("friendly_name", "Garage"));
            plugin.onEvent("ks.ha.entity.binary_sensor.garage_door", garageOn);

            Map<String, Object> patioOn = new HashMap<>();
            patioOn.put("state", "on");
            plugin.onEvent("ks.ha.entity.binary_sensor.patio_window", patioOn);

            assert Arrays.asList("Garage", "Patio window").equals(plugin.currentAlarmOpenSensorLabels())
                : "Unexpected open sensor labels: " + plugin.currentAlarmOpenSensorLabels();

            Map<String, Object> garageOff = new HashMap<>();
            garageOff.put("state", "off");
            plugin.onEvent("ks.ha.entity.binary_sensor.garage_door", garageOff);

            assert Collections.singletonList("Patio window").equals(plugin.currentAlarmOpenSensorLabels())
                : "Closing garage must remove it from open labels: " + plugin.currentAlarmOpenSensorLabels();
        } finally {
            plugin.stop();
        }
    }

    private static void testClockCardSecondsAndDashboardCardsVisibility() throws Exception {
        Map<String, Object> clock = HearthUiPlugin.buildClockCardData(1765000000000L, java.util.Locale.FRANCE);
        assert clock.get("time24") instanceof String && ((String) clock.get("time24")).matches("\\d{2}:\\d{2}")
            : "Expected HH:mm time24: " + clock.get("time24");
        assert clock.get("time24Sec") instanceof String && ((String) clock.get("time24Sec")).matches("\\d{2}:\\d{2}:\\d{2}")
            : "Expected HH:mm:ss time24Sec: " + clock.get("time24Sec");
        assert clock.get("time12Sec") instanceof String && !((String) clock.get("time12Sec")).isEmpty()
            : "Expected non-empty time12Sec";
        assert clock.get("timeSec") instanceof String && !((String) clock.get("timeSec")).isEmpty()
            : "Expected non-empty timeSec";

        ModalHost host = new ModalHost();
        HearthUiPlugin plugin = new HearthUiPlugin();
        plugin.start(host, Collections.emptyMap());
        try {
            assert host.subscriptions.contains("dashboard.cards")
                : "Plugin should subscribe to dashboard.cards";
            assert plugin.isClockCardShown() : "Clock card visibility should default to true before host report";

            Map<String, Object> hiddenCards = new HashMap<>();
            Map<String, Object> hiddenClock = new HashMap<>();
            hiddenClock.put("placed", 1);
            hiddenClock.put("shown", 0);
            hiddenCards.put(HearthUiPlugin.CARD_KEY_CLOCK_WEATHER, hiddenClock);
            Map<String, Object> hiddenPayload = new HashMap<>();
            hiddenPayload.put("placed", 1);
            hiddenPayload.put("shown", 0);
            hiddenPayload.put("cards", hiddenCards);

            plugin.onEvent("ks.dashboard.cards", hiddenPayload);
            assert !plugin.isClockCardShown() : "Clock card should be marked hidden";

            int countBeforeShow = host.clockPublishCount;
            Map<String, Object> shownCards = new HashMap<>();
            Map<String, Object> shownClock = new HashMap<>();
            shownClock.put("placed", 1);
            shownClock.put("shown", 1);
            shownCards.put(HearthUiPlugin.CARD_KEY_CLOCK_WEATHER, shownClock);
            Map<String, Object> shownPayload = new HashMap<>();
            shownPayload.put("placed", 1);
            shownPayload.put("shown", 1);
            shownPayload.put("cards", shownCards);

            plugin.onEvent("ks.dashboard.cards", shownPayload);
            assert plugin.isClockCardShown() : "Clock card should be marked shown";
            assert host.clockPublishCount > countBeforeShow
                : "Becoming visible should immediately publish fresh clock data";
        } finally {
            plugin.stop();
        }
    }

    private static void testIgnoresMissingOrPlaceholderEntityWhenNoneDiscovered() throws Exception {
        ModalHost host = new ModalHost();
        HearthUiPlugin plugin = new HearthUiPlugin();
        plugin.start(host, Collections.emptyMap());
        try {
            plugin.execute(
                HearthUiPlugin.CMD_OPEN_DROPDOWN,
                Collections.<String, Object>singletonMap("args", Collections.singletonList("_"))
            );
            assert host.overlays.isEmpty() : "Placeholder '_' with no HA entities must not open modal";

            plugin.execute(HearthUiPlugin.CMD_OPEN_DROPDOWN, Collections.emptyMap());
            assert host.overlays.isEmpty() : "Empty args with no HA entities must not open modal";
        } finally {
            plugin.stop();
        }
    }

    private static void testAutoDiscoversEntityWhenCalledWithoutArgs() throws Exception {
        ModalHost host = new ModalHost();
        HearthUiPlugin plugin = new HearthUiPlugin();
        plugin.start(host, Collections.emptyMap());
        try {
            plugin.execute(HearthUiPlugin.CMD_OPEN_ALARM_KEYPAD, Collections.emptyMap());
            assert host.activeHaSubscriptions.containsKey(ModalOverlayController.DISCOVER_SUB_KEY)
                : "Expected render_template discovery subscription";
            Map<String, Object> subMsg = host.activeHaSubscriptions.get(ModalOverlayController.DISCOVER_SUB_KEY);
            assert "render_template".equals(subMsg.get("type")) : "Expected render_template type";

            plugin.onEvent(
                "ks.ha.subscription." + ModalOverlayController.DISCOVER_SUB_KEY,
                templateEvent("alarm_control_panel.home")
            );
            assert !host.activeHaSubscriptions.containsKey(ModalOverlayController.DISCOVER_SUB_KEY)
                : "Discovery subscription must unsubscribe immediately after result";
            assert host.overlays.containsKey(ModalOverlayController.OVERLAY_KEY)
                : "Expected auto-discovered alarm modal";
            assert host.subscriptions.contains("ha.entity.alarm_control_panel.home")
                : "Expected discovered alarm entity subscription";

            plugin.execute(HearthUiPlugin.CMD_OPEN_CLIMATE, Collections.emptyMap());
            plugin.onEvent(
                "ks.ha.subscription." + ModalOverlayController.DISCOVER_SUB_KEY,
                templateEvent("climate.living_room")
            );
            assert host.subscriptions.contains("ha.entity.climate.living_room")
                : "Expected auto-discovered climate entity";

            plugin.execute(HearthUiPlugin.CMD_OPEN_DROPDOWN, Collections.emptyMap());
            plugin.onEvent(
                "ks.ha.subscription." + ModalOverlayController.DISCOVER_SUB_KEY,
                templateEvent("input_select.scene_mode")
            );
            assert host.subscriptions.contains("ha.entity.input_select.scene_mode")
                : "Expected auto-discovered input_select entity";
        } finally {
            plugin.stop();
        }
    }

    private static Map<String, Object> templateEvent(String result) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("type", "event");
        payload.put("event", Collections.<String, Object>singletonMap("result", result));
        return payload;
    }

    private static void testOverlayClosedEventClearsSubscriptions() throws Exception {
        ModalHost host = new ModalHost();
        HearthUiPlugin plugin = new HearthUiPlugin();
        plugin.start(host, Collections.emptyMap());
        try {
            plugin.execute(
                HearthUiPlugin.CMD_OPEN_DROPDOWN,
                Collections.<String, Object>singletonMap("args", Collections.singletonList("input_select.ambiance"))
            );
            assert host.subscriptions.contains("ha.entity.input_select.ambiance");

            plugin.onEvent(
                "overlay.closed",
                Collections.<String, Object>singletonMap("key", ModalOverlayController.OVERLAY_KEY)
            );
            assert !host.subscriptions.contains("ha.entity.input_select.ambiance")
                : "overlay.closed should release modal entity subscriptions";
        } finally {
            plugin.stop();
        }
    }

    private static void testAcceptsArrayArgs() throws Exception {
        ModalHost host = new ModalHost();
        HearthUiPlugin plugin = new HearthUiPlugin();
        plugin.start(host, Collections.emptyMap());
        try {
            plugin.execute(
                HearthUiPlugin.CMD_OPEN_DROPDOWN,
                Collections.<String, Object>singletonMap("args", new String[] { "select.mode" })
            );
            assert host.overlays.containsKey(ModalOverlayController.OVERLAY_KEY);
            assert host.subscriptions.contains("ha.entity.select.mode");
        } finally {
            plugin.stop();
        }
    }
}
