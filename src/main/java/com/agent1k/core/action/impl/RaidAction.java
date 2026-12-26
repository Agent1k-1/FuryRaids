package com.agent1k.core.action.impl;

import com.agent1k.FuryRaids;
import com.agent1k.core.action.Action;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

public final class RaidAction implements Action {
    private final String kind;
    public RaidAction(String kind) {
        this.kind = kind;
    }

    @Override
    public void send(@NotNull CommandSender sender, @NotNull String content) {
        if (!(sender instanceof Player player)) return;
        var plugin = FuryRaids.instance();
        var raids = plugin.getRaids();
        if (raids == null) return;
        var region = raids.gui().context(player);
        if (region == null) region = plugin.getRegionGUI().getOpenRegion(player);
        if (region == null) { raids.message(player, "region-no-territoria"); return; }
        switch (kind) {
            case "open-shield" -> raids.gui().open(player, region, "night-shield");
            case "open-protection-hours" -> raids.gui().open(player, region, "protection-hours");
            case "open-region" -> plugin.getRegionGUI().open(player, region.getId());
            case "charge-shield" -> { raids.shield().charge(player, region); raids.gui().open(player, region, "night-shield"); }
            case "set-protection-hour" -> {
                try { raids.hours().select(player, region, Integer.parseInt(content.trim())); }
                catch (NumberFormatException e) { raids.message(player, "raid-invalid-hour"); }
                raids.gui().open(player, region, "protection-hours");
            }
            default -> { }
        }
    }
}
