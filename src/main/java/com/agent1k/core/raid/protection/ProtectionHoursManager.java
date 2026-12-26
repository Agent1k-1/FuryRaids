package com.agent1k.core.raid.protection;

import com.agent1k.FuryRaids;
import com.agent1k.core.region.data.RegionData;
import com.agent1k.core.raid.RaidState;
import org.bukkit.entity.Player;
import java.util.Map;

public final class ProtectionHoursManager {
    private final FuryRaids plugin;
    public ProtectionHoursManager(FuryRaids plugin) {
        this.plugin = plugin;
    }

    public void select(Player player, RegionData region, int hour) {
        var raids = plugin.getRaids();
        var config = raids.config();
        if (!raids.canManage(player, region)) { raids.message(player, "raid-owner-only"); return; }
        if (!config.enabled("protection-hours") || !config.enabled("night-siege")) { raids.message(player, "raid-disabled"); return; }
        if (hour < 0 || hour > 23) { raids.message(player, "raid-invalid-hour"); return; }
        long now = System.currentTimeMillis();
        long cooldown = config.count("protection-hours", "change-cooldown-days") * 86400000L;
        RaidState old = region.getRaid().copy();
        if (region.getRaid().protectionChangedAt > 0 && now < region.getRaid().protectionChangedAt + cooldown) {
            raids.message(player, "raid-hours-cooldown", Map.of("seconds", String.valueOf((region.getRaid().protectionChangedAt + cooldown - now + 999) / 1000)));
            return;
        }
        if (raids.combatLocked(region)) { raids.message(player, "raid-combat-locked"); return; }
        region.getRaid().protectionHour = hour;
        region.getRaid().protectionChangedAt = now;
        if (!plugin.getRegionManager().persist(region)) {
            region.setRaid(old);
            raids.message(player, "error-region-storage");
            return;
        }
        raids.message(player, "raid-hours-changed", Map.of("hour", String.format("%02d:00", hour)));
    }
}
