// SPDX-License-Identifier: Apache-2.0
package fr.snosky.hearthui;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import me.jxl.kiosk.plugins.PluginHost;

/**
 * Thin helper wrapping SDK 1 Home Assistant reads ({@code host.read}) and service calls ({@code ha}).
 */
final class HaServiceClient {
    private HaServiceClient() {}

    static void getConfig(PluginHost host, PluginHost.CommandCallback callback) {
        if (host == null) {
            if (callback != null) callback.onResult(false, null, "Host unavailable");
            return;
        }
        try {
            host.haCall(
                Collections.<String, Object>singletonMap("type", "get_config"),
                callback != null ? callback : (ok, data, error) -> {}
            );
        } catch (UnsupportedOperationException | IllegalStateException error) {
            if (callback != null) callback.onResult(false, null, error.getMessage());
        }
    }

    static void readEntity(PluginHost host, String entityId, PluginHost.CommandCallback callback) {
        if (host == null || !VoiceSkinController.isValidEntityId(entityId)) {
            if (callback != null) callback.onResult(false, null, "Entit\u00e9 invalide");
            return;
        }
        try {
            host.executeCommand(
                "getHaEntityState",
                Collections.<String, Object>singletonMap("entityId", entityId),
                callback
            );
        } catch (UnsupportedOperationException | IllegalStateException error) {
            if (callback != null) callback.onResult(false, null, error.getMessage());
        }
    }

    static void callService(
        PluginHost host,
        String domain,
        String service,
        Map<String, Object> serviceData,
        String targetEntityId,
        PluginHost.CommandCallback callback
    ) {
        if (host == null || domain == null || domain.isEmpty() || service == null || service.isEmpty()) {
            if (callback != null) callback.onResult(false, null, "Service invalide");
            return;
        }
        Map<String, Object> message = new HashMap<>();
        message.put("type", "call_service");
        message.put("domain", domain);
        message.put("service", service);
        if (serviceData != null && !serviceData.isEmpty()) {
            message.put("service_data", new HashMap<>(serviceData));
        }
        if (targetEntityId != null && !targetEntityId.isEmpty()) {
            message.put("target", Collections.singletonMap("entity_id", targetEntityId));
        }
        try {
            host.haCall(message, callback != null ? callback : (ok, data, error) -> {});
        } catch (UnsupportedOperationException | IllegalStateException error) {
            if (callback != null) callback.onResult(false, null, error.getMessage());
        }
    }

    static void callServiceWithResponse(
        PluginHost host,
        String domain,
        String service,
        Map<String, Object> serviceData,
        String targetEntityId,
        PluginHost.CommandCallback callback
    ) {
        if (host == null || domain == null || domain.isEmpty() || service == null || service.isEmpty()) {
            if (callback != null) callback.onResult(false, null, "Service invalide");
            return;
        }
        Map<String, Object> message = new HashMap<>();
        message.put("type", "call_service");
        message.put("domain", domain);
        message.put("service", service);
        if (serviceData != null && !serviceData.isEmpty()) {
            message.put("service_data", new HashMap<>(serviceData));
        }
        if (targetEntityId != null && !targetEntityId.isEmpty()) {
            message.put("target", Collections.singletonMap("entity_id", targetEntityId));
        }
        message.put("return_response", Boolean.TRUE);
        try {
            host.haCall(message, callback != null ? callback : (ok, data, error) -> {});
        } catch (UnsupportedOperationException | IllegalStateException error) {
            if (callback != null) callback.onResult(false, null, error.getMessage());
        }
    }

    static void subscribeRenderTemplate(
        PluginHost host,
        String key,
        String template,
        PluginHost.CommandCallback callback
    ) {
        if (host == null || key == null || key.isEmpty() || template == null || template.isEmpty()) {
            if (callback != null) callback.onResult(false, null, "Template invalide");
            return;
        }
        Map<String, Object> message = new HashMap<>();
        message.put("type", "render_template");
        message.put("template", template);
        try {
            host.haSubscribe(key, message, callback != null ? callback : (ok, data, error) -> {});
        } catch (UnsupportedOperationException | IllegalStateException error) {
            if (callback != null) callback.onResult(false, null, error.getMessage());
        }
    }

    static void sendMassCommand(
        PluginHost host,
        String configEntryId,
        String command,
        Map<String, Object> data,
        PluginHost.CommandCallback callback
    ) {
        Map<String, Object> serviceData = new HashMap<>();
        serviceData.put("command", command);
        serviceData.put("config_entry_id", configEntryId);
        if (data != null && !data.isEmpty()) {
            serviceData.put("data", new HashMap<>(data));
        }
        callServiceWithResponse(host, "mass_queue", "send_command", serviceData, null, callback);
    }

    static void getMusicAssistantQueue(
        PluginHost host,
        String entityId,
        PluginHost.CommandCallback callback
    ) {
        callServiceWithResponse(host, "music_assistant", "get_queue", null, entityId, callback);
    }

    static void getMassQueueItems(
        PluginHost host,
        String entityId,
        int limitAfter,
        PluginHost.CommandCallback callback
    ) {
        Map<String, Object> serviceData = new HashMap<>();
        serviceData.put("entity", entityId);
        serviceData.put("limit_before", Integer.valueOf(0));
        serviceData.put("limit_after", Integer.valueOf(limitAfter));
        callServiceWithResponse(host, "mass_queue", "get_queue_items", serviceData, null, callback);
    }

    static void getCalendarEvents(
        PluginHost host,
        List<String> entityIds,
        String startDateTimeIso,
        String endDateTimeIso,
        PluginHost.CommandCallback callback
    ) {
        if (host == null || entityIds == null || entityIds.isEmpty()) {
            if (callback != null) callback.onResult(false, null, "Aucun calendrier");
            return;
        }
        Map<String, Object> serviceData = new HashMap<>();
        serviceData.put("start_date_time", startDateTimeIso);
        serviceData.put("end_date_time", endDateTimeIso);

        Map<String, Object> message = new HashMap<>();
        message.put("type", "call_service");
        message.put("domain", "calendar");
        message.put("service", "get_events");
        message.put("service_data", serviceData);
        message.put("target", Collections.<String, Object>singletonMap("entity_id", entityIds));
        message.put("return_response", Boolean.TRUE);
        try {
            host.haCall(message, callback != null ? callback : (ok, data, error) -> {});
        } catch (UnsupportedOperationException | IllegalStateException error) {
            if (callback != null) callback.onResult(false, null, error.getMessage());
        }
    }

    static void setClimateTemperature(
        PluginHost host,
        String entityId,
        double temperature,
        PluginHost.CommandCallback callback
    ) {
        double rounded = Math.round(temperature * 10.0) / 10.0;
        callService(
            host,
            "climate",
            "set_temperature",
            Collections.<String, Object>singletonMap("temperature", rounded),
            entityId,
            callback
        );
    }

    static void setClimateHvacMode(
        PluginHost host,
        String entityId,
        String hvacMode,
        PluginHost.CommandCallback callback
    ) {
        if (hvacMode == null || hvacMode.isEmpty()) return;
        callService(
            host,
            "climate",
            "set_hvac_mode",
            Collections.<String, Object>singletonMap("hvac_mode", hvacMode),
            entityId,
            callback
        );
    }

    static void selectOption(PluginHost host, String entityId, String option, PluginHost.CommandCallback callback) {
        String domain = domainOf(entityId);
        String serviceDomain = "input_select".equals(domain) ? "input_select" : "select";
        Map<String, Object> data = Collections.<String, Object>singletonMap("option", option);
        callService(host, serviceDomain, "select_option", data, entityId, callback);
    }

    static void toggleEntity(PluginHost host, String entityId, PluginHost.CommandCallback callback) {
        String domain = domainOf(entityId);
        if ("script".equals(domain) || "scene".equals(domain)) {
            callService(host, domain, "turn_on", null, entityId, callback);
        } else if ("button".equals(domain) || "input_button".equals(domain)) {
            callService(host, domain, "press", null, entityId, callback);
        } else {
            callService(host, "homeassistant", "toggle", null, entityId, callback);
        }
    }

    static void setNumericValue(PluginHost host, String entityId, double value, PluginHost.CommandCallback callback) {
        String domain = domainOf(entityId);
        if ("light".equals(domain)) {
            int pct = Math.max(0, Math.min(100, (int) Math.round(value)));
            if (pct == 0) {
                callService(host, "light", "turn_off", null, entityId, callback);
            } else {
                callService(host, "light", "turn_on", Collections.<String, Object>singletonMap("brightness_pct", pct), entityId, callback);
            }
        } else if ("media_player".equals(domain)) {
            double level = Math.max(0.0, Math.min(1.0, value / 100.0));
            callService(host, "media_player", "volume_set", Collections.<String, Object>singletonMap("volume_level", level), entityId, callback);
        } else if ("number".equals(domain)) {
            callService(host, "number", "set_value", Collections.<String, Object>singletonMap("value", value), entityId, callback);
        } else {
            callService(host, "input_number", "set_value", Collections.<String, Object>singletonMap("value", value), entityId, callback);
        }
    }

    static void disarmAlarm(PluginHost host, String entityId, String pinCode, PluginHost.CommandCallback callback) {
        boolean isAlarmo = entityId != null && entityId.contains("alarmo");
        if (isAlarmo) {
            Map<String, Object> data = new HashMap<>();
            data.put("entity_id", entityId);
            data.put("code", pinCode);
            callService(host, "alarmo", "disarm", data, null, callback);
        } else {
            Map<String, Object> data = Collections.<String, Object>singletonMap("code", pinCode);
            callService(host, "alarm_control_panel", "alarm_disarm", data, entityId, callback);
        }
    }

    static void armAlarm(PluginHost host, String entityId, String mode, PluginHost.CommandCallback callback) {
        boolean isAlarmo = entityId != null && entityId.contains("alarmo");
        if (isAlarmo) {
            Map<String, Object> data = new HashMap<>();
            data.put("entity_id", entityId);
            data.put("mode", mode);
            callService(host, "alarmo", "arm", data, null, callback);
        } else {
            String service = "night".equals(mode) ? "alarm_arm_night"
                : ("vacation".equals(mode) ? "alarm_arm_vacation"
                : ("home".equals(mode) ? "alarm_arm_home" : "alarm_arm_away"));
            callService(host, "alarm_control_panel", service, null, entityId, callback);
        }
    }

    static void runDotAction(PluginHost host, String dotAction, PluginHost.CommandCallback callback) {
        if (dotAction == null) return;
        String trimmed = dotAction.trim();
        String targetEntityId = null;
        int at = trimmed.indexOf('@');
        if (at > 0 && at < trimmed.length() - 1) {
            targetEntityId = trimmed.substring(at + 1).trim();
            trimmed = trimmed.substring(0, at).trim();
        }
        int dot = trimmed.indexOf('.');
        if (dot <= 0 || dot >= trimmed.length() - 1) {
            if (callback != null) callback.onResult(false, null, "Action invalide: " + trimmed);
            return;
        }
        String domain = trimmed.substring(0, dot);
        String service = trimmed.substring(dot + 1);
        callService(host, domain, service, null, targetEntityId, callback);
    }

    static void setInputDatetimeTime(PluginHost host, String entityId, String hhmm, PluginHost.CommandCallback callback) {
        if (hhmm == null || hhmm.length() < 5) return;
        String timeStr = hhmm.length() == 5 ? (hhmm + ":00") : hhmm;
        callService(host, "input_datetime", "set_datetime", Collections.<String, Object>singletonMap("time", timeStr), entityId, callback);
    }

    /** Nudges an {@code HH:MM} or {@code HH:MM:SS} clock string by {@code deltaMinutes} with 24h wrap. */
    static String nudgeHhmm(String rawTime, int deltaMinutes) {
        int hours = 7;
        int minutes = 0;
        if (rawTime != null) {
            String[] parts = rawTime.trim().split(":");
            if (parts.length >= 2) {
                try {
                    hours = Integer.parseInt(parts[0]);
                    minutes = Integer.parseInt(parts[1]);
                } catch (NumberFormatException ignored) {}
            }
        }
        int total = ((hours * 60 + minutes + deltaMinutes) % 1440 + 1440) % 1440;
        int h = total / 60;
        int m = total % 60;
        return (h < 10 ? "0" : "") + h + ":" + (m < 10 ? "0" : "") + m;
    }

    /** Parses an ISO-8601 timestamp into epoch millis, or returns -1 on failure (Java 8 / API 24 safe). */
    static long parseIsoEpochMs(String raw) {
        if (raw == null) return -1L;
        String s = raw.trim();
        if (s.length() < 10) return -1L;
        try {
            int year = Integer.parseInt(s.substring(0, 4));
            int month = Integer.parseInt(s.substring(5, 7));
            int day = Integer.parseInt(s.substring(8, 10));
            int hour = 0;
            int min = 0;
            int sec = 0;
            java.util.TimeZone tz = java.util.TimeZone.getDefault();

            if (s.length() >= 16 && (s.charAt(10) == 'T' || s.charAt(10) == ' ')) {
                hour = Integer.parseInt(s.substring(11, 13));
                min = Integer.parseInt(s.substring(14, 16));
                int idx = 16;
                if (s.length() >= 19 && s.charAt(16) == ':') {
                    sec = Integer.parseInt(s.substring(17, 19));
                    idx = 19;
                }
                // Skip fractional seconds
                if (idx < s.length() && s.charAt(idx) == '.') {
                    idx++;
                    while (idx < s.length() && Character.isDigit(s.charAt(idx))) idx++;
                }
                if (idx < s.length()) {
                    char tzChar = s.charAt(idx);
                    if (tzChar == 'Z' || tzChar == 'z') {
                        tz = java.util.TimeZone.getTimeZone("UTC");
                    } else if (tzChar == '+' || tzChar == '-') {
                        String off = s.substring(idx);
                        if (off.length() == 5 && off.indexOf(':') < 0) {
                            off = off.substring(0, 3) + ":" + off.substring(3);
                        }
                        tz = java.util.TimeZone.getTimeZone("GMT" + off);
                    }
                }
            }
            java.util.Calendar cal = new java.util.GregorianCalendar(tz);
            cal.clear();
            cal.set(year, month - 1, day, hour, min, sec);
            return cal.getTimeInMillis();
        } catch (RuntimeException ignored) {
            return -1L;
        }
    }

    static String domainOf(String entityId) {
        if (entityId == null) return "";
        int dot = entityId.indexOf('.');
        return dot > 0 ? entityId.substring(0, dot) : "";
    }
}
