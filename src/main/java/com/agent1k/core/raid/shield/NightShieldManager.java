package com.agent1k.core.raid.shield;

import com.agent1k.FuryRaids;
import com.agent1k.core.region.data.RegionData;
import com.agent1k.core.raid.RaidState;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import java.util.Map;

public final class NightShieldManager {
    private final FuryRaids plugin;
    public NightShieldManager(FuryRaids plugin) {
        this.plugin = plugin;
    }

    public void charge(Player player, RegionData region) {
        var raids = plugin.getRaids();
        var config = raids.config();
        if (!raids.canManage(player, region)) { raids.message(player, "raid-owner-only"); return; }
        if (!config.enabled("night-shield")) { raids.message(player, "raid-disabled"); return; }
        if (region.getMaxDurability() <= 0) { raids.message(player, "raid-invulnerable"); return; }
        if (raids.combatLocked(region)) { raids.message(player, "raid-combat-locked"); return; }
        double capacity = config.number("night-shield", "capacity");
        if (region.getRaid().shield >= capacity) { raids.message(player, "raid-shield-full"); return; }
        ItemStack cost = new ItemStack(config.material("night-shield", "charge.material", false), config.count("night-shield", "charge.amount"));
        if (!player.getInventory().containsAtLeast(cost, cost.getAmount())) { raids.message(player, "raid-shield-resources"); return; }
        RaidState old = region.getRaid().copy();
        region.getRaid().shield = Math.min(capacity, old.shield + config.number("night-shield", "charge.restore"));
        if (!plugin.getRegionManager().persist(region)) {
            region.setRaid(old);
            raids.message(player, "error-region-storage");
            return;
        }
        player.getInventory().removeItem(cost);
        raids.message(player, "raid-shield-charged", Map.of("charge", raids.format(region.getRaid().shield)));
    }
}
