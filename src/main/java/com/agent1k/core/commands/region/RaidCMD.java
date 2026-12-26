package com.agent1k.core.commands.region;

import com.agent1k.FuryRaids;
import com.agent1k.core.commands.SubCommand;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import java.util.*;

public final class RaidCMD extends SubCommand {
    private final boolean admin;
    public RaidCMD(FuryRaids plugin, boolean admin) {
        super(plugin);
        this.admin = admin;
    }

    @Override
    public @NotNull
    String getName() {
        return "raid";
    }

    @Override
    public @NotNull
    String getPermission() {
        return admin ? "eregionplus.admin" : "eregionplus.raid";
    }

    @Override
    public void execute(@NotNull CommandSender sender, @NotNull String[] args) {
        var raids = plugin.getRaids();
        if (raids == null) return;
        String action = args.length == 0 ? "status" : args[0].toLowerCase(Locale.ROOT);
        if (action.equals("status")) {
            raids.message(sender, "raid-status", Map.of("status", plugin.getMessages().getText(raids.dangerous().active(java.time.Instant.now()) ? "raid-active" : "raid-inactive")));
            return;
        }
        if (admin) {
            if (action.equals("start") || action.equals("stop")) {
                int minutes = raids.config().count("dangerous-night", "schedule.duration-minutes");
                try { if (args.length > 1) minutes = Integer.parseInt(args[1]); }
                catch (NumberFormatException e) { raids.message(sender, "raid-admin-usage"); return; }
                if (minutes < 1 || minutes > 10080) { raids.message(sender, "raid-admin-usage"); return; }
                if (!raids.config().enabled("dangerous-night")) { raids.message(sender, "raid-disabled"); return; }
                raids.message(sender, raids.dangerous().force(action.equals("start"), minutes) ? "raid-admin-done" : "error-region-storage");
                return;
            }
            if (action.equals("givebeacon") && args.length >= 2) {
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) { raids.message(sender, "player-offline", Map.of("player", args[1])); return; }
                int count = 1;
                try { if (args.length > 2) count = Integer.parseInt(args[2]); }
                catch (NumberFormatException e) { raids.message(sender, "raid-admin-usage"); return; }
                if (count < 1 || count > 64) { raids.message(sender, "raid-admin-usage"); return; }
                target.getInventory().addItem(raids.beacons().item(count)).values().forEach(item -> target.getWorld().dropItemNaturally(target.getLocation(), item));
                raids.message(sender, "raid-admin-done");
                return;
            }
            raids.message(sender, "raid-admin-usage"); return;
        }
        if (!(sender instanceof Player player)) { raids.message(sender, "raid-player-only"); return; }
        var region = plugin.getRegionManager().at(player.getLocation());
        if (region == null) { raids.message(sender, "region-no-territoria"); return; }
        if (action.equals("shield")) raids.gui().open(player, region, "night-shield");
        else if (action.equals("hours")) raids.gui().open(player, region, "protection-hours");
        else raids.message(sender, "raid-usage");
    }

    @Override
    public @NotNull
    List<String> tabComplete(@NotNull CommandSender sender, @NotNull String[] args) {
        if (args.length == 1) return (admin ? List.of("status", "start", "stop", "givebeacon") : List.of("status", "shield", "hours")).stream().filter(s -> s.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        if (admin && args.length == 2 && args[0].equalsIgnoreCase("givebeacon")) return Bukkit.getOnlinePlayers().stream().map(Player::getName).filter(s -> s.toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
        return List.of();
    }
}
