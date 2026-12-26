package com.agent1k.core.raid;

import com.agent1k.FuryRaids;
import com.agent1k.core.config.raid.RaidConfig;
import com.agent1k.core.region.data.RegionData;
import com.agent1k.core.raid.siege.NightSiegeManager;
import com.agent1k.core.raid.alarm.NightAlarmManager;
import com.agent1k.core.raid.shield.NightShieldManager;
import com.agent1k.core.raid.protection.ProtectionHoursManager;
import com.agent1k.core.raid.dangerousnight.*;
import com.agent1k.core.raid.beacon.SiegeBeaconManager;
import com.agent1k.core.gui.RaidGUI;
import com.agent1k.core.raid.schedule.RaidSchedule;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.command.CommandSender;
import org.bukkit.scheduler.BukkitTask;
import java.time.*;
import java.util.*;

public final class RaidManager {
    private final FuryRaids plugin;
    private RaidConfig config;
    private NightSiegeManager siege;
    private final NightAlarmManager alarm = new NightAlarmManager();
    private final NightShieldManager shield;
    private final ProtectionHoursManager hours;
    private final DangerousNightManager dangerous;
    private final TrophyManager trophies;
    private final SiegeBeaconManager beacons;
    private final RaidDamageCalculator calculator;
    private final RaidGUI gui;
    private BukkitTask task;
    private boolean wasNight;

    public RaidManager(FuryRaids plugin) {
        this.plugin = plugin;
        config = new RaidConfig(plugin);
        siege = new NightSiegeManager(config);
        shield = new NightShieldManager(plugin);
        hours = new ProtectionHoursManager(plugin);
        Map<String, String> devices = plugin.loadRaidDevices();
        dangerous = new DangerousNightManager(this, devices.get("dangerous-night"));
        trophies = new TrophyManager(this);
        beacons = new SiegeBeaconManager(this, devices);
        calculator = new RaidDamageCalculator(this);
        gui = new RaidGUI(this);
    }

    public void start() {
        Bukkit.getPluginManager().registerEvents(beacons, plugin);
        Bukkit.getPluginManager().registerEvents(gui, plugin);
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1, 20);
    }

    public void reload() {
        RaidConfig loaded = new RaidConfig(plugin);
        gui.reload();
        config = loaded;
        siege = new NightSiegeManager(config);
    }

    private void tick() {
        Instant now = Instant.now();
        dangerous.tick(now);
        boolean night = config.enabled("night-siege") && !dangerous.active(now) && RaidSchedule.daily(now, config.zone,
                config.time("night-siege", "schedule.start"), config.time("night-siege", "schedule.end")).contains(now);
        if (night != wasNight && config.file("night-siege").getBoolean("announcements.enabled")) {
            broadcast(night ? "night-siege-start" : "night-siege-end", Map.of("end", config.text("night-siege", "schedule.end"),
                    "reduction", format((1 - config.number("night-siege", "damage-multiplier")) * 100)));
        }
        wasNight = night;
        beacons.tick(now);
    }

    public boolean canManage(Player player, RegionData region) {
        if (region == null || (!region.getOwner().equals(player.getUniqueId()) && !player.hasPermission("eregionplus.admin"))) return false;
        var world = Bukkit.getWorld(region.getWorld());
        return world != null && plugin.getWorldGuardHook().canBuild(player, new Location(world, region.getX(), region.getY(), region.getZ()));
    }

    public boolean combatLocked(RegionData region) {
        return (plugin.getCores() != null && plugin.getCores().remainingCooldown(region) > 0)
                || System.currentTimeMillis() - region.getLastDamageTime() < config.count("protection-hours", "combat-lock-seconds") * 1000L
                || beacons.hasLive(region, Instant.now());
    }

    public void committed(RegionData region, RaidDamageCalculator.Result hit) {
        if (hit.alarmStarted()) {
            owner(region, "raid-alarm-start", Map.of("seconds", String.valueOf(config.count("night-alarm", "duration-seconds"))));
            telegram(region, "raid-alarm", Map.of("region_alarm_seconds", String.valueOf(config.count("night-alarm", "duration-seconds"))));
        }
        if (hit.shieldNotice()) {
            owner(region, "raid-shield-damaged", Map.of("charge", format(region.getRaid().shield)));
            telegram(region, "raid-shield", Map.of("region_shield_charge", format(region.getRaid().shield)));
        }
    }

    public String placeholder(RegionData region, String key) {
        Instant now = Instant.now();
        return switch (key) {
            case "night_siege_status" -> status(region != null && siege.active(region, now) && !dangerous.active(now));
            case "night_siege_remaining" -> region == null ? "" : remainingNight(region, now);
            case "night_siege_reduction" -> format((1 - config.number("night-siege", "damage-multiplier")) * 100);
            case "shield_charge" -> region == null ? "" : format(region.getRaid().shield);
            case "shield_capacity" -> format(config.number("night-shield", "capacity"));
            case "durability_exact" -> region == null ? "" : format(Math.max(0, region.getDurability() - region.getRaid().damageRemainder));
            case "protection_hour" -> region == null ? "" : region.getRaid().protectionHour < 0 ? plugin.getMessages().getText("raid-global-hours") : String.format("%02d:00", region.getRaid().protectionHour);
            case "dangerous_night_status" -> status(dangerous.active(now));
            case "dangerous_night_remaining" -> config.enabled("dangerous-night") ? String.valueOf(Math.max(0, dangerous.remaining(now) / 1000)) : "0";
            case "dangerous_night_multiplier" -> format(config.number("dangerous-night", "damage-multiplier"));
            case "alarm_remaining" -> region == null ? "" : String.valueOf(Math.max(0, (region.getRaid().alarmUntil - now.toEpochMilli() + 999) / 1000));
            default -> null;
        };
    }

    private String remainingNight(RegionData region, Instant now) {
        var window = siege.window(region, now);
        Instant target = window.contains(now) ? window.end() : window.start();
        return String.valueOf(Math.max(0, Duration.between(now, target).getSeconds()));
    }

    private String status(boolean active) {
        return plugin.getMessages().getText(active ? "raid-active" : "raid-inactive");
    }

    public String format(double value) {
        return java.math.BigDecimal.valueOf(value).setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    public void message(CommandSender sender, String key) {
        message(sender, key, Map.of());
    }

    public void message(CommandSender sender, String key, Map<String, String> params) {
        plugin.getMessages().send(sender, key, params);
    }

    public void broadcast(String key, Map<String, String> params) {
        for (Player p : Bukkit.getOnlinePlayers()) message(p, key, params);
    }

    public void owner(RegionData region, String key, Map<String, String> params) {
        Player p = Bukkit.getPlayer(region.getOwner());
        if (p != null) message(p, key, params);
    }

    public void telegram(RegionData region, String key, Map<String, String> params) {
        if (plugin.getTelegram() != null) plugin.getTelegram().raid(region, key, params);
    }

    public void shutdown() {
        if (task != null) task.cancel();
        gui.closeAll();
    }

    public FuryRaids plugin() {
        return plugin;
    }

    public RaidConfig config() {
        return config;
    }

    public NightSiegeManager siege() {
        return siege;
    }

    public NightAlarmManager alarm() {
        return alarm;
    }

    public NightShieldManager shield() {
        return shield;
    }

    public ProtectionHoursManager hours() {
        return hours;
    }

    public DangerousNightManager dangerous() {
        return dangerous;
    }

    public TrophyManager trophies() {
        return trophies;
    }

    public SiegeBeaconManager beacons() {
        return beacons;
    }

    public RaidDamageCalculator calculator() {
        return calculator;
    }

    public RaidGUI gui() {
        return gui;
    }
}
