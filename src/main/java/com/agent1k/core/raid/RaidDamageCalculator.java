package com.agent1k.core.raid;

import com.agent1k.core.region.data.RegionData;
import java.time.Instant;

public final class RaidDamageCalculator {
    private final RaidManager raids;
    public RaidDamageCalculator(RaidManager raids) {
        this.raids = raids;
    }

    public record Result(int damage, RaidState state, boolean alarmStarted, boolean shieldNotice, boolean dangerous) { }

    public Result calculate(RegionData region, int raw, Instant now) {
        RaidState state = region.getRaid().copy();
        var config = raids.config();
        boolean dangerous = raids.dangerous().active(now);
        boolean night = raids.siege().active(region, now) && !dangerous;
        boolean alarm = false;
        double damage = raw;
        if (dangerous) damage *= config.number("dangerous-night", "damage-multiplier");
        else if (night) {
            double multiplier = config.number("night-siege", "damage-multiplier");
            if (raids.beacons().weakens(region, now)) {
                multiplier = 1 - (1 - multiplier) * config.number("siege-beacon", "protection-remaining-percent") / 100;
            }
            damage *= multiplier;
            alarm = raids.alarm().trigger(state, raids.siege().window(region, now), now, config);
            if (config.enabled("night-alarm") && state.alarmUntil > now.toEpochMilli()) damage *= config.number("night-alarm", "damage-multiplier");
        }
        double spent = 0;
        if (night && config.enabled("night-shield")) {
            spent = Math.min(Math.min(state.shield, config.number("night-shield", "capacity")), damage * config.number("night-shield", "absorb-percent") / 100);
            state.shield -= spent;
            damage -= spent;
        }
        boolean notice = spent > 0 && (state.shield <= 0 || now.toEpochMilli() - state.shieldNoticeAt >= config.count("night-shield", "notification-cooldown-seconds") * 1000L);
        if (notice) state.shieldNoticeAt = now.toEpochMilli();
        double total = damage + state.damageRemainder;
        int whole = (int) Math.min(Integer.MAX_VALUE, Math.floor(total + 1.0e-9));
        state.damageRemainder = Math.max(0, Math.min(Math.nextDown(1.0), total - whole));
        return new Result(whole, state, alarm, notice, dangerous);
    }
}
