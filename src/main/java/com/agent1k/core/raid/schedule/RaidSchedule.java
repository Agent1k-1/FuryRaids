package com.agent1k.core.raid.schedule;

import java.time.*;

public final class RaidSchedule {
    private RaidSchedule() {
    }

    public record Window(Instant start, Instant end) {
        public boolean contains(Instant time) {
            return !time.isBefore(start) && time.isBefore(end);
        }
    }

    public static Window daily(Instant now, ZoneId zone, LocalTime start, LocalTime end) {
        LocalDate date = now.atZone(zone).toLocalDate();
        Window today = on(date, zone, start, end);
        Window yesterday = on(date.minusDays(1), zone, start, end);
        if (yesterday.contains(now)) return yesterday;
        return today;
    }

    private static Window on(LocalDate date, ZoneId zone, LocalTime start, LocalTime end) {
        return new Window(date.atTime(start).atZone(zone).toInstant(),
                (end.isAfter(start) ? date : date.plusDays(1)).atTime(end).atZone(zone).toInstant());
    }

    public static Window weekly(Instant now, ZoneId zone, DayOfWeek day, LocalTime time, int minutes) {
        LocalDate date = now.atZone(zone).toLocalDate();
        int back = Math.floorMod(date.getDayOfWeek().getValue() - day.getValue(), 7);
        Instant start = date.minusDays(back).atTime(time).atZone(zone).toInstant();
        if (start.isAfter(now)) start = date.minusDays(back + 7).atTime(time).atZone(zone).toInstant();
        return new Window(start, start.plusSeconds(minutes * 60L));
    }

    public static Window nextWeekly(Instant now, ZoneId zone, DayOfWeek day, LocalTime time, int minutes) {
        Window current = weekly(now, zone, day, time, minutes);
        Instant next = current.start().atZone(zone).plusWeeks(1).toInstant();
        return new Window(next, next.plusSeconds(minutes * 60L));
    }
}
