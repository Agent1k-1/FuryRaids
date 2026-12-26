package com.agent1k.core.raid.dangerousnight;

import com.agent1k.core.raid.RaidManager;
import com.agent1k.core.raid.schedule.RaidSchedule;
import java.time.*;
import java.util.*;

public final class DangerousNightManager {
    private final RaidManager raids;
    private boolean wasActive;
    private Instant previous;
    private long forcedUntil;
    private long suppressedUntil;

    public DangerousNightManager(RaidManager raids, String persisted) {
        this.raids = raids;
        if (persisted != null) {
            String[] parts = persisted.split(":");
            forcedUntil = Long.parseLong(parts[0]);
            suppressedUntil = Long.parseLong(parts[1]);
        }
    }

    private RaidSchedule.Window scheduled(Instant now) {
        var c = raids.config();
        return RaidSchedule.weekly(now, ZoneId.of(c.text("dangerous-night", "schedule.timezone")),
                DayOfWeek.valueOf(c.text("dangerous-night", "schedule.day").toUpperCase(Locale.ROOT)),
                c.time("dangerous-night", "schedule.start"), c.count("dangerous-night", "schedule.duration-minutes"));
    }

    public boolean active(Instant now) {
        return raids.config().enabled("dangerous-night") && now.toEpochMilli() >= suppressedUntil
                && (now.toEpochMilli() < forcedUntil || scheduled(now).contains(now));
    }

    public long remaining(Instant now) {
        if (active(now)) return Math.max(forcedUntil, scheduled(now).contains(now) ? scheduled(now).end().toEpochMilli() : 0) - now.toEpochMilli();
        var c = raids.config();
        return RaidSchedule.nextWeekly(now, ZoneId.of(c.text("dangerous-night", "schedule.timezone")),
                DayOfWeek.valueOf(c.text("dangerous-night", "schedule.day").toUpperCase(Locale.ROOT)),
                c.time("dangerous-night", "schedule.start"), c.count("dangerous-night", "schedule.duration-minutes")).start().toEpochMilli() - now.toEpochMilli();
    }

    public boolean force(boolean start, int minutes) {
        long now = System.currentTimeMillis();
        long nextForced = start ? now + minutes * 60000L : 0;
        long nextSuppressed = start ? 0 : Math.max(forcedUntil, scheduled(Instant.ofEpochMilli(now)).end().toEpochMilli());
        try { raids.plugin().saveRaidDevice("dangerous-night", nextForced + ":" + nextSuppressed).join(); }
        catch (RuntimeException e) { return false; }
        forcedUntil = nextForced;
        suppressedUntil = nextSuppressed;
        tick(Instant.ofEpochMilli(now));
        return true;
    }

    public void tick(Instant now) {
        boolean active = active(now);
        boolean announce = raids.config().file("dangerous-night").getBoolean("announcements.enabled");
        if (active != wasActive && announce) raids.broadcast(active ? "dangerous-night-start" : "dangerous-night-end",
                Map.of("multiplier", raids.format(raids.config().number("dangerous-night", "damage-multiplier"))));
        if (!active && announce && raids.config().enabled("dangerous-night") && previous != null) {
            long remaining = remaining(now);
            long before = remaining + Duration.between(previous, now).toMillis();
            for (int minute : raids.config().file("dangerous-night").getIntegerList("announcements.warning-minutes")) {
                long threshold = minute * 60000L;
                if (before > threshold && remaining <= threshold) raids.broadcast("dangerous-night-warning", Map.of("minutes", String.valueOf(minute)));
            }
        }
        wasActive = active;
        previous = now;
    }
}
