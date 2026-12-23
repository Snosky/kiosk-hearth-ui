// SPDX-License-Identifier: Apache-2.0
package fr.snosky.hearthui;

import java.util.Map;

/** Unit tests for {@link AlarmKeypadStateController}. */
public final class AlarmKeypadStateControllerTest {
    public static void main(String[] args) {
        testDigitBackspaceClearAndMasking();
        testMaxPinLengthAndInactivityExpiry();
        testArmServiceMapping();
        System.out.println("AlarmKeypadStateControllerTest passed");
    }

    @SuppressWarnings("unchecked")
    private static void testDigitBackspaceClearAndMasking() {
        AlarmKeypadStateController ctrl = new AlarmKeypadStateController();
        String eid = "alarm_control_panel.home";

        ctrl.handleAction(eid, "digit", "1", 1000L);
        ctrl.handleAction(eid, "digit", "2", 1100L);
        ctrl.handleAction(eid, "digit", "3", 1200L);
        ctrl.handleAction(eid, "digit", "x", 1300L); // ignored

        Map<String, Object> snap = ctrl.buildSnapshot();
        Map<String, Object> row = (Map<String, Object>) snap.get(eid);
        if (row == null || !"\u2022\u2022\u2022".equals(row.get("masked")) || !Integer.valueOf(3).equals(row.get("len"))) {
            throw new AssertionError("Unexpected masked snapshot: " + snap);
        }
        if (snap.toString().contains("123")) {
            throw new AssertionError("Raw PIN leaked into snapshot!");
        }

        ctrl.handleAction(eid, "backspace", "", 1400L);
        row = (Map<String, Object>) ctrl.buildSnapshot().get(eid);
        if (!Integer.valueOf(2).equals(row.get("len"))) {
            throw new AssertionError("Expected len 2 after backspace, got " + row.get("len"));
        }

        ctrl.handleAction(eid, "clear", "", 1500L);
        row = (Map<String, Object>) ctrl.buildSnapshot().get(eid);
        if (!"".equals(row.get("masked")) || !Integer.valueOf(0).equals(row.get("len"))) {
            throw new AssertionError("Expected empty buffer after clear, got " + row);
        }
    }

    @SuppressWarnings("unchecked")
    private static void testMaxPinLengthAndInactivityExpiry() {
        AlarmKeypadStateController ctrl = new AlarmKeypadStateController();
        String eid = "alarm_control_panel.home";
        for (int i = 0; i < 20; i++) {
            ctrl.handleAction(eid, "digit", String.valueOf(i % 10), 1000L);
        }
        Map<String, Object> row = (Map<String, Object>) ctrl.buildSnapshot().get(eid);
        if (!Integer.valueOf(AlarmKeypadStateController.MAX_PIN_LENGTH).equals(row.get("len"))) {
            throw new AssertionError("Expected len capped at " + AlarmKeypadStateController.MAX_PIN_LENGTH);
        }

        ctrl.tick(1000L + AlarmKeypadStateController.INACTIVITY_TIMEOUT_MS + 1L);
        row = (Map<String, Object>) ctrl.buildSnapshot().get(eid);
        if (!Integer.valueOf(0).equals(row.get("len"))) {
            throw new AssertionError("Expected buffer cleared after inactivity timeout");
        }
    }

    private static void testArmServiceMapping() {
        if (!"alarm_arm_home".equals(AlarmKeypadStateController.armServiceForMode("home"))
            || !"alarm_arm_night".equals(AlarmKeypadStateController.armServiceForMode("armed_night"))
            || !"alarm_arm_away".equals(AlarmKeypadStateController.armServiceForMode("away"))
            || !"alarm_arm_vacation".equals(AlarmKeypadStateController.armServiceForMode("vacation"))
            || AlarmKeypadStateController.armServiceForMode("invalid") != null) {
            throw new AssertionError("Unexpected armServiceForMode mapping");
        }
    }
}
