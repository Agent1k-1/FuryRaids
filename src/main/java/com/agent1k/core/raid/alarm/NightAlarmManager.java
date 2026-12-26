package com.agent1k.core.raid.alarm;

import com.agent1k.core.config.raid.RaidConfig;
import com.agent1k.core.raid.RaidState;
import com.agent1k.core.raid.schedule.RaidSchedule;
import java.time.Instant;

public final class NightAlarmManager {
    public boolean trigger(RaidState state, RaidSchedule.Window window, Instant now, RaidConfig config) {
        long cycle = window.start().toEpochMilli();
        if (!config.enabled("night-alarm") || state.alarmCycle >= cycle) return false;
        state.alarmCycle = cycle;
        state.alarmUntil = Math.min(window.end().toEpochMilli(), now.toEpochMilli() + config.count("night-alarm", "duration-seconds") * 1000L);
        return true;
    }
}
