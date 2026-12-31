// SPDX-License-Identifier: Apache-2.0
package fr.snosky.hearthui;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.GregorianCalendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import me.jxl.kiosk.plugins.PluginHost;

/**
 * Discovers Home Assistant {@code calendar.*} entities via Kiosk Satellite's native
 * {@code getCalendars} / {@code calendars.state} API (plus per-card {@code getCardSettings}),
 * fetches Today &amp; Tomorrow events via {@code calendar.get_events}, and publishes a
 * template-ready {@code data.agenda} snapshot for {@code hearth-agenda}.
 *
 * <p>Honors Kiosk Satellite {@code 2026.12.17+} {@code hidden} chip state and {@code 2026.12.28+}
 * per-user personal calendar privacy on {@code user.state} switches.
 */
final class AgendaController {
    static final String CARD_DATA_KEY = "agenda";
    static final int MAX_VISIBLE_EVENTS = 5;
    static final int MAX_PUBLISHED_EVENTS = 40;
    static final long REFRESH_INTERVAL_MS = 10L * 60L * 1000L;
    static final long ERROR_RETRY_INTERVAL_MS = 15L * 1000L;

    static final class CalendarDef {
        final String entityId;
        final String label;
        final String dotColor;
        final boolean hidden;

        CalendarDef(String entityId, String label, String dotColor) {
            this(entityId, label, dotColor, false);
        }

        CalendarDef(String entityId, String label, String dotColor, boolean hidden) {
            this.entityId = entityId;
            this.label = label;
            this.dotColor = dotColor;
            this.hidden = hidden;
        }
    }

    static final class EventItem {
        final String summary;
        final String timeStr;
        final String todayTimeStr;
        final String dotColor;
        final String calLabel;
        final String entityId;
        final long sortKey;
        final boolean isToday;
        final boolean hidden;

        EventItem(
            String summary,
            String timeStr,
            String todayTimeStr,
            String dotColor,
            String calLabel,
            String entityId,
            long sortKey,
            boolean isToday
        ) {
            this(summary, timeStr, todayTimeStr, dotColor, calLabel, entityId, sortKey, isToday, false);
        }

        EventItem(
            String summary,
            String timeStr,
            String todayTimeStr,
            String dotColor,
            String calLabel,
            String entityId,
            long sortKey,
            boolean isToday,
            boolean hidden
        ) {
            this.summary = summary;
            this.timeStr = timeStr;
            this.todayTimeStr = todayTimeStr;
            this.dotColor = dotColor;
            this.calLabel = calLabel;
            this.entityId = entityId;
            this.sortKey = sortKey;
            this.isToday = isToday;
            this.hidden = hidden;
        }
    }

    private static final String[] DOT_PALETTE = {
        "#dca255", // Honey / Accent
        "#45c289", // Sage Green
        "#5eb0f2", // Sky Blue
        "#cb90b9", // Plum
        "#f0b143"  // Amber
    };

    private PluginHost host;
    private HearthI18n i18n;
    private String parsedLanguage = "";
    private List<CalendarDef> discoveredCalendars = Collections.emptyList();
    private Set<String> extraCardCalendars = Collections.emptySet();
    private boolean discoveryDone;
    private long lastFetchMs;
    private boolean loaded;
    private boolean error;
    private List<EventItem> items = Collections.emptyList();
    private List<EventItem> todayItems = Collections.emptyList();
    private Map<String, Object> lastPublished;

    synchronized void attach(PluginHost host, HearthI18n i18n, long nowMs) {
        this.host = host;
        this.i18n = i18n;
        this.parsedLanguage = i18n != null ? i18n.language() : "";
        this.discoveredCalendars = Collections.emptyList();
        this.extraCardCalendars = Collections.emptySet();
        this.discoveryDone = false;
        this.loaded = false;
        this.error = false;
        this.items = Collections.emptyList();
        this.todayItems = Collections.emptyList();
        this.lastFetchMs = 0L;
        this.lastPublished = null;
        publishSnapshot(true);
        refreshNow(nowMs);
    }

    synchronized void configure(HearthI18n i18n, long nowMs) {
        String prevLang = this.i18n != null ? this.i18n.language() : "";
        this.i18n = i18n;
        String nextLang = i18n != null ? i18n.language() : "";
        boolean langChanged = !prevLang.equals(nextLang) || (!items.isEmpty() && !nextLang.equals(parsedLanguage));

        if (langChanged) {
            publishSnapshot(true);
            if (!items.isEmpty()) {
                this.lastFetchMs = 0L;
                refreshNow(nowMs);
            }
        } else {
            publishSnapshot(false);
        }
    }

    synchronized void setExtraCardCalendars(Set<String> cardCalendars, long nowMs) {
        Set<String> next = cardCalendars == null ? Collections.<String>emptySet() : new HashSet<>(cardCalendars);
        if (next.equals(this.extraCardCalendars)) return;
        this.extraCardCalendars = next;
        if (host != null && discoveryDone) {
            lastFetchMs = nowMs;
            fetchEvents(nowMs);
        }
    }

    synchronized void onActiveUserChanged(long nowMs) {
        if (host == null) return;
        discoveryDone = false;
        refreshNow(nowMs);
    }

    synchronized boolean needsQuickRetry() {
        return !loaded || error;
    }

    synchronized void maybeRefresh(long nowMs) {
        if (host == null) return;
        long interval = (!loaded || error) ? ERROR_RETRY_INTERVAL_MS : REFRESH_INTERVAL_MS;
        if (lastFetchMs == 0L || (nowMs - lastFetchMs) >= interval) {
            refreshNow(nowMs);
        }
    }

    synchronized void refreshNow(final long nowMs) {
        if (host == null) return;
        lastFetchMs = nowMs;
        if (!discoveryDone) {
            discoverAndFetch(nowMs);
        } else {
            fetchEvents(nowMs);
        }
    }

    synchronized void detach() {
        host = null;
        lastPublished = null;
    }

    private void safeLog(String message) {
        PluginHost h = this.host;
        if (h == null) return;
        try {
            h.log(message);
        } catch (Throwable ignored) {}
    }

    synchronized void onCalendarsStateEvent(Map<String, Object> payload, long nowMs) {
        if (host == null) return;
        List<CalendarDef> found = parseCalendarsResponse(payload);
        if (found.isEmpty() && discoveryDone && discoveredCalendars.isEmpty()) return;
        discoveredCalendars = found;
        discoveryDone = true;
        lastFetchMs = nowMs;
        fetchEvents(nowMs);
    }

    private void discoverAndFetch(final long nowMs) {
        PluginHost h = this.host;
        if (h == null) return;
        try {
            h.executeCommand("getCalendars", Collections.<String, Object>emptyMap(), (ok, data, err) -> {
                synchronized (AgendaController.this) {
                    if (host == null) return;
                    if (ok && data != null) {
                        List<CalendarDef> found = parseCalendarsResponse(data);
                        discoveredCalendars = found;
                        discoveryDone = true;
                        safeLog("Agenda discovered " + found.size() + " calendar(s) via getCalendars");
                    } else {
                        safeLog("Agenda getCalendars failed: " + err);
                    }
                    fetchEvents(nowMs);
                }
            });
        } catch (UnsupportedOperationException | IllegalStateException error) {
            safeLog("Agenda getCalendars unavailable: " + error.getMessage());
            fetchEvents(nowMs);
        }
    }

    static List<CalendarDef> parseCalendarsResponse(Object rawData) {
        List<?> rawList = null;
        if (rawData instanceof List) {
            rawList = (List<?>) rawData;
        } else if (rawData instanceof Map) {
            Object nested = ((Map<?, ?>) rawData).get("calendars");
            if (nested instanceof List) {
                rawList = (List<?>) nested;
            }
        }
        if (rawList == null) return Collections.emptyList();

        List<CalendarDef> found = new ArrayList<>();
        for (Object item : rawList) {
            if (!(item instanceof Map)) continue;
            Map<?, ?> entry = (Map<?, ?>) item;
            Object eidObj = entry.get("entity");
            if (!(eidObj instanceof String)) eidObj = entry.get("entity_id");
            if (!(eidObj instanceof String)) continue;
            String eid = ((String) eidObj).trim();
            if (!eid.startsWith("calendar.")) continue;

            String label = prettifyEntityId(eid);
            Object nameObj = entry.get("name");
            if (nameObj instanceof String && !((String) nameObj).trim().isEmpty()) {
                label = ((String) nameObj).trim();
            }

            String color = DOT_PALETTE[found.size() % DOT_PALETTE.length];
            Object colorObj = entry.get("color");
            if (colorObj instanceof String) {
                String c = ((String) colorObj).trim();
                if (c.startsWith("#") && (c.length() == 7 || c.length() == 9)) {
                    color = c;
                }
            }
            boolean hidden = Boolean.TRUE.equals(entry.get("hidden"));
            found.add(new CalendarDef(eid, label, color, hidden));
        }
        return found;
    }

    private List<CalendarDef> effectiveCalendars() {
        List<CalendarDef> merged = new ArrayList<>(discoveredCalendars);
        Set<String> seen = new HashSet<>(merged.size());
        for (CalendarDef def : merged) {
            seen.add(def.entityId);
        }
        if (!extraCardCalendars.isEmpty()) {
            List<String> sortedExtras = new ArrayList<>(extraCardCalendars);
            Collections.sort(sortedExtras);
            for (String eid : sortedExtras) {
                if (seen.add(eid)) {
                    String color = DOT_PALETTE[merged.size() % DOT_PALETTE.length];
                    // Mark extra calendars (not in Settings > Calendar) as hidden for unfiltered views
                    merged.add(new CalendarDef(eid, prettifyEntityId(eid), color, true));
                }
            }
        }
        return merged;
    }

    private void fetchEvents(final long nowMs) {
        if (host == null) return;
        final List<CalendarDef> snapshotCals = effectiveCalendars();
        if (snapshotCals.isEmpty()) {
            items = Collections.emptyList();
            todayItems = Collections.emptyList();
            loaded = discoveryDone;
            error = false;
            publishSnapshot(false);
            return;
        }

        List<String> entityIds = new ArrayList<>(snapshotCals.size());
        for (CalendarDef def : snapshotCals) entityIds.add(def.entityId);

        Calendar start = new GregorianCalendar();
        start.setTimeInMillis(nowMs);
        start.set(Calendar.HOUR_OF_DAY, 0);
        start.set(Calendar.MINUTE, 0);
        start.set(Calendar.SECOND, 0);
        start.set(Calendar.MILLISECOND, 0);

        Calendar end = (Calendar) start.clone();
        end.add(Calendar.DAY_OF_MONTH, 1);
        end.set(Calendar.HOUR_OF_DAY, 23);
        end.set(Calendar.MINUTE, 59);
        end.set(Calendar.SECOND, 59);

        String startIso = formatLocalIso(start);
        String endIso = formatLocalIso(end);
        final String todayKey = formatDateKey(start);

        HaServiceClient.getCalendarEvents(host, entityIds, startIso, endIso, (ok, data, err) -> {
            synchronized (AgendaController.this) {
                if (host == null) return;
                if (!ok || !(data instanceof Map)) {
                    try { host.log("Agenda calendar.get_events failed: " + err); } catch (Throwable ignored) {}
                    loaded = true;
                    error = true;
                    publishSnapshot(false);
                    return;
                }
                HearthI18n loc = this.i18n;
                List<EventItem> allParsed = parseResponse((Map<?, ?>) data, snapshotCals, todayKey, loc);
                List<EventItem> nextToday = new ArrayList<>();
                for (EventItem ev : allParsed) {
                    if (ev.isToday) nextToday.add(ev);
                }
                items = allParsed;
                todayItems = nextToday;
                parsedLanguage = loc != null ? loc.language() : "";
                loaded = true;
                error = false;
                safeLog("Agenda fetched " + allParsed.size() + " event(s) (" + nextToday.size() + " today)");
                publishSnapshot(false);
            }
        });
    }

    static List<EventItem> parseResponse(
        Map<?, ?> rawData,
        List<CalendarDef> defs,
        String todayKey,
        HearthI18n i18n
    ) {
        Map<?, ?> payload = rawData;
        if (rawData.get("response") instanceof Map) {
            payload = (Map<?, ?>) rawData.get("response");
        }
        String todayLbl = i18n != null ? i18n.get("cards.agenda_day_today", "Today") : "Today";
        String tomorrowLbl = i18n != null ? i18n.get("cards.agenda_day_tomorrow", "Tomorrow") : "Tomorrow";
        String allDayLbl = i18n != null ? i18n.get("cards.agenda_all_day", "All day") : "All day";
        String defaultSummary = i18n != null ? i18n.get("cards.agenda_event_default", "Event") : "Event";

        List<EventItem> merged = new ArrayList<>();
        for (CalendarDef cal : defs) {
            Object calObj = payload.get(cal.entityId);
            if (!(calObj instanceof Map)) continue;
            Object evsObj = ((Map<?, ?>) calObj).get("events");
            if (!(evsObj instanceof List)) continue;
            for (Object item : (List<?>) evsObj) {
                if (!(item instanceof Map)) continue;
                Map<?, ?> ev = (Map<?, ?>) item;
                String startRaw = extractStartValue(ev.get("start"));
                String summary = ev.get("summary") instanceof String ? ((String) ev.get("summary")).trim() : "";
                if (summary.isEmpty()) summary = defaultSummary;

                boolean allDay = !startRaw.isEmpty() && startRaw.length() <= 10;
                String timeStr;
                String todayTimeStr;
                boolean isToday;
                long sortKey;

                if (allDay) {
                    if (startRaw.compareTo(todayKey) < 0) {
                        timeStr = todayLbl + " \u00b7 " + allDayLbl;
                        todayTimeStr = allDayLbl;
                        isToday = true;
                    } else {
                        isToday = startRaw.equals(todayKey);
                        String dayPrefix = isToday ? todayLbl : tomorrowLbl;
                        timeStr = dayPrefix + " \u00b7 " + allDayLbl;
                        todayTimeStr = allDayLbl;
                    }
                    long parsed = HaServiceClient.parseIsoEpochMs(startRaw);
                    sortKey = parsed > 0L ? parsed : 0L;
                } else {
                    long epoch = HaServiceClient.parseIsoEpochMs(startRaw);
                    if (epoch > 0L) {
                        Calendar c = new GregorianCalendar();
                        c.setTimeInMillis(epoch);
                        String evKey = formatDateKey(c);
                        isToday = evKey.compareTo(todayKey) <= 0;
                        String dayPrefix = isToday ? todayLbl : tomorrowLbl;
                        int hh = c.get(Calendar.HOUR_OF_DAY);
                        int mm = c.get(Calendar.MINUTE);
                        String hhmm = (hh < 10 ? "0" : "") + hh + ":" + (mm < 10 ? "0" : "") + mm;
                        timeStr = dayPrefix + " " + hhmm;
                        todayTimeStr = hhmm;
                        sortKey = epoch;
                    } else {
                        timeStr = todayLbl;
                        todayTimeStr = todayLbl;
                        isToday = true;
                        sortKey = 0L;
                    }
                }
                merged.add(new EventItem(
                    summary,
                    timeStr,
                    todayTimeStr,
                    cal.dotColor,
                    cal.label,
                    cal.entityId,
                    sortKey,
                    isToday,
                    cal.hidden
                ));
            }
        }
        Collections.sort(merged, new Comparator<EventItem>() {
            @Override
            public int compare(EventItem a, EventItem b) {
                return Long.compare(a.sortKey, b.sortKey);
            }
        });
        return merged;
    }

    private void publishSnapshot(boolean force) {
        if (host == null) return;
        List<EventItem> visibleDefaultItems = filterVisible(items);
        List<EventItem> visibleDefaultToday = filterVisible(todayItems);

        Map<String, Object> out = new HashMap<>();
        out.put("loaded", loaded);
        out.put("error", error);
        out.put("count", visibleDefaultItems.size());
        out.put("overflow", Math.max(0, visibleDefaultItems.size() - MAX_VISIBLE_EVENTS));
        out.put("todayCount", visibleDefaultToday.size());
        out.put("todayOverflow", Math.max(0, visibleDefaultToday.size() - MAX_VISIBLE_EVENTS));
        if (!loaded) {
            String msg = i18n != null ? i18n.get("common.loading", "Loading\u2026") : "Loading\u2026";
            out.put("emptyText", msg);
            out.put("todayEmptyText", msg);
        } else if (error) {
            String msg = i18n != null ? i18n.get("common.unavailable", "Unavailable") : "Unavailable";
            out.put("emptyText", msg);
            out.put("todayEmptyText", msg);
        } else {
            out.put("emptyText", i18n != null
                ? i18n.get("cards.agenda_empty", "No events scheduled today or tomorrow.")
                : "No events scheduled today or tomorrow.");
            out.put("todayEmptyText", i18n != null
                ? i18n.get("cards.agenda_today_empty", "Nothing scheduled today.")
                : "Nothing scheduled today.");
        }

        for (int i = 0; i < MAX_VISIBLE_EVENTS; i++) {
            boolean vis = i < visibleDefaultItems.size();
            out.put("e" + i + "_visible", vis);
            if (vis) {
                EventItem ev = visibleDefaultItems.get(i);
                out.put("e" + i + "_summary", ev.summary);
                out.put("e" + i + "_time", ev.timeStr);
                out.put("e" + i + "_dot", ev.dotColor);
                out.put("e" + i + "_cal", ev.calLabel);
            } else {
                out.put("e" + i + "_summary", "");
                out.put("e" + i + "_time", "");
                out.put("e" + i + "_dot", DOT_PALETTE[0]);
                out.put("e" + i + "_cal", "");
            }

            boolean tVis = i < visibleDefaultToday.size();
            out.put("t" + i + "_visible", tVis);
            if (tVis) {
                EventItem tev = visibleDefaultToday.get(i);
                out.put("t" + i + "_summary", tev.summary);
                out.put("t" + i + "_time", tev.todayTimeStr);
                out.put("t" + i + "_dot", tev.dotColor);
                out.put("t" + i + "_cal", tev.calLabel);
            } else {
                out.put("t" + i + "_summary", "");
                out.put("t" + i + "_time", "");
                out.put("t" + i + "_dot", DOT_PALETTE[0]);
                out.put("t" + i + "_cal", "");
            }
        }

        out.put("events", toEventMapList(items, MAX_PUBLISHED_EVENTS));
        out.put("todayEvents", toEventMapList(todayItems, MAX_PUBLISHED_EVENTS));

        if (!force && out.equals(lastPublished)) return;
        lastPublished = out;
        try {
            host.publishCardData(CARD_DATA_KEY, out);
        } catch (UnsupportedOperationException | IllegalStateException | IllegalArgumentException error) {
            safeLog("Agenda publishCardData failed: " + error.getMessage());
        }
    }

    private static List<EventItem> filterVisible(List<EventItem> source) {
        if (source.isEmpty()) return Collections.emptyList();
        List<EventItem> out = new ArrayList<>(source.size());
        for (EventItem ev : source) {
            if (!ev.hidden) out.add(ev);
        }
        return out;
    }

    static String extractStartValue(Object rawStart) {
        if (rawStart instanceof String) return ((String) rawStart).trim();
        if (rawStart instanceof Map) {
            Map<?, ?> m = (Map<?, ?>) rawStart;
            Object dt = m.get("dateTime");
            if (dt instanceof String && !((String) dt).trim().isEmpty()) return ((String) dt).trim();
            Object d = m.get("date");
            if (d instanceof String && !((String) d).trim().isEmpty()) return ((String) d).trim();
        }
        return "";
    }

    static List<Map<String, Object>> toEventMapList(List<EventItem> source, int limit) {
        int cap = Math.min(source.size(), limit);
        List<Map<String, Object>> list = new ArrayList<>(cap);
        for (int i = 0; i < cap; i++) {
            EventItem ev = source.get(i);
            Map<String, Object> row = new HashMap<>();
            row.put("summary", ev.summary);
            row.put("time", ev.timeStr);
            row.put("todayTime", ev.todayTimeStr);
            row.put("dot", ev.dotColor);
            row.put("cal", ev.calLabel);
            row.put("entity", ev.entityId);
            row.put("hidden", ev.hidden);
            list.add(row);
        }
        return list;
    }

    private static String prettifyEntityId(String entityId) {
        if (entityId == null) return "";
        int dot = entityId.indexOf('.');
        String base = dot >= 0 ? entityId.substring(dot + 1) : entityId;
        String spaced = base.replace('_', ' ').trim();
        if (spaced.isEmpty()) return entityId;
        return Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1);
    }

    static String formatDateKey(Calendar cal) {
        int y = cal.get(Calendar.YEAR);
        int m = cal.get(Calendar.MONTH) + 1;
        int d = cal.get(Calendar.DAY_OF_MONTH);
        return String.format(Locale.US, "%04d-%02d-%02d", y, m, d);
    }

    static String formatLocalIso(Calendar cal) {
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
        fmt.setTimeZone(cal.getTimeZone());
        String base = fmt.format(cal.getTime());
        int offsetMs = cal.getTimeZone().getOffset(cal.getTimeInMillis());
        String sign = offsetMs >= 0 ? "+" : "-";
        int absMin = Math.abs(offsetMs) / 60000;
        int offH = absMin / 60;
        int offM = absMin % 60;
        return base + String.format(Locale.US, "%s%02d:%02d", sign, offH, offM);
    }
}
