package com.agent1k.core.raid.siege;

import com.agent1k.core.config.raid.RaidConfig;
import com.agent1k.core.region.data.RegionData;
import com.agent1k.core.raid.schedule.RaidSchedule;
import java.time.*;

public final class NightSiegeManager {
    private final RaidConfig config;
    public NightSiegeManager(RaidConfig config) {
        this.config = config;
    }

    public RaidSchedule.Window window(RegionData region, Instant now) {
        boolean personal = config.enabled("protection-hours") && region.getRaid().protectionHour >= 0;
        LocalTime start = personal ? LocalTime.of(region.getRaid().protectionHour, 0) : config.time("night-siege", "schedule.start");
        LocalTime end = personal ? start.plusHours(config.count("protection-hours", "duration-hours"))
                : config.time("night-siege", "schedule.end");
        return RaidSchedule.daily(now, config.zone, start, end);
    }

    public boolean active(RegionData region, Instant now) {
        return config.enabled("night-siege") && window(region, now).contains(now);
    }
}
