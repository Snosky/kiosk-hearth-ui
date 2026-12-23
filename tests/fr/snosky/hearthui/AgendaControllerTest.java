// SPDX-License-Identifier: Apache-2.0
package fr.snosky.hearthui;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Unit tests for {@link AgendaController} per-card calendar event export. */
public final class AgendaControllerTest {
    public static void main(String[] args) {
        testParseCalendarsResponseReadsEntityNameAndColor();
        testParseResponseIncludesEntityIdAndBuildsMaps();
        testParseResponseSupportsMapStartAndUnwrappedPayload();
        testToEventMapListRespectsLimit();
        System.out.println("AgendaControllerTest passed");
    }

    private static void testParseCalendarsResponseReadsEntityNameAndColor() {
        Map<String, Object> cal1 = new HashMap<>();
        cal1.put("entity", "calendar.home");
        cal1.put("name", "Maison");
        cal1.put("color", "#45c289");

        Map<String, Object> cal2 = new HashMap<>();
        cal2.put("entity_id", "calendar.work");
        cal2.put("name", "Travail");

        Map<String, Object> payload = Collections.<String, Object>singletonMap(
            "calendars",
            Arrays.asList(cal1, cal2)
        );
        List<AgendaController.CalendarDef> parsed = AgendaController.parseCalendarsResponse(payload);
        if (parsed.size() != 2) {
            throw new AssertionError("Expected 2 calendars, got " + parsed.size());
        }
        if (!"calendar.home".equals(parsed.get(0).entityId)
            || !"Maison".equals(parsed.get(0).label)
            || !"#45c289".equals(parsed.get(0).dotColor)) {
            throw new AssertionError("Unexpected first calendar: " + parsed.get(0).entityId);
        }
        if (!"calendar.work".equals(parsed.get(1).entityId)
            || !"Travail".equals(parsed.get(1).label)) {
            throw new AssertionError("Unexpected second calendar: " + parsed.get(1).entityId);
        }
    }

    private static void testParseResponseSupportsMapStartAndUnwrappedPayload() {
        List<AgendaController.CalendarDef> defs = Arrays.asList(
            new AgendaController.CalendarDef("calendar.home", "Home", "#dca255"),
            new AgendaController.CalendarDef("calendar.work", "Work", "#45c289")
        );

        Map<String, Object> allDay = new HashMap<>();
        allDay.put("start", Collections.<String, Object>singletonMap("date", "2026-12-24"));
        allDay.put("summary", "Meal plan");

        Map<String, Object> timed = new HashMap<>();
        timed.put("start", Collections.<String, Object>singletonMap("dateTime", "2026-12-24T18:00:00+01:00"));
        timed.put("summary", "Dinner");

        Map<String, Object> payload = new HashMap<>();
        payload.put("calendar.home", Collections.<String, Object>singletonMap("events", Collections.singletonList(allDay)));
        payload.put("calendar.work", Collections.<String, Object>singletonMap("events", Collections.singletonList(timed)));

        List<AgendaController.EventItem> parsed = AgendaController.parseResponse(payload, defs, "2026-12-23", null);
        if (parsed.size() != 2) {
            throw new AssertionError("Expected 2 events from map start values, got " + parsed.size());
        }
        if (parsed.get(0).isToday || parsed.get(1).isToday) {
            throw new AssertionError("Expected both events to be tomorrow (isToday == false)");
        }
        if (!"calendar.home".equals(parsed.get(0).entityId) && !"calendar.work".equals(parsed.get(0).entityId)) {
            throw new AssertionError("Unexpected entityId: " + parsed.get(0).entityId);
        }
    }

    private static void testParseResponseIncludesEntityIdAndBuildsMaps() {
        List<AgendaController.CalendarDef> defs = Arrays.asList(
            new AgendaController.CalendarDef("calendar.home", "Home", "#dca255"),
            new AgendaController.CalendarDef("calendar.work", "Work", "#45c289")
        );

        Map<String, Object> ev1 = new HashMap<>();
        ev1.put("start", "2026-12-23T09:00:00+01:00");
        ev1.put("summary", "Standup");

        Map<String, Object> ev2 = new HashMap<>();
        ev2.put("start", "2026-12-24");
        ev2.put("summary", "Holiday");

        Map<String, Object> homeCal = Collections.<String, Object>singletonMap(
            "events",
            Collections.singletonList(ev2)
        );
        Map<String, Object> workCal = Collections.<String, Object>singletonMap(
            "events",
            Collections.singletonList(ev1)
        );

        Map<String, Object> response = new HashMap<>();
        response.put("calendar.home", homeCal);
        response.put("calendar.work", workCal);

        List<AgendaController.EventItem> parsed = AgendaController.parseResponse(
            Collections.<String, Object>singletonMap("response", response),
            defs,
            "2026-12-23",
            null
        );
        if (parsed.size() != 2) {
            throw new AssertionError("Expected 2 events, got " + parsed.size());
        }
        if (!"calendar.work".equals(parsed.get(0).entityId) || !parsed.get(0).isToday) {
            throw new AssertionError("Expected first event from calendar.work today");
        }
        if (!"calendar.home".equals(parsed.get(1).entityId) || parsed.get(1).isToday) {
            throw new AssertionError("Expected second event from calendar.home tomorrow");
        }

        List<Map<String, Object>> maps = AgendaController.toEventMapList(parsed, 10);
        if (maps.size() != 2) {
            throw new AssertionError("Expected 2 event maps, got " + maps.size());
        }
        Map<String, Object> first = maps.get(0);
        if (!"calendar.work".equals(first.get("entity"))
            || !"Standup".equals(first.get("summary"))
            || !"Work".equals(first.get("cal"))
            || !"#45c289".equals(first.get("dot"))) {
            throw new AssertionError("Unexpected first event map: " + first);
        }
    }

    private static void testToEventMapListRespectsLimit() {
        List<AgendaController.EventItem> items = Arrays.asList(
            new AgendaController.EventItem("A", "Today 10:00", "10:00", "#dca255", "Home", "calendar.home", 1L, true),
            new AgendaController.EventItem("B", "Today 11:00", "11:00", "#dca255", "Home", "calendar.home", 2L, true),
            new AgendaController.EventItem("C", "Today 12:00", "12:00", "#dca255", "Home", "calendar.home", 3L, true)
        );
        List<Map<String, Object>> maps = AgendaController.toEventMapList(items, 2);
        if (maps.size() != 2) {
            throw new AssertionError("Expected limit of 2, got " + maps.size());
        }
    }
}
