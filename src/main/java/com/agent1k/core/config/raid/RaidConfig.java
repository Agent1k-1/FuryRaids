package com.agent1k.core.config.raid;

import com.agent1k.FuryRaids;
import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import java.time.*;
import java.util.*;

public final class RaidConfig {
    private final Map<String, FileConfiguration> files;
    public final ZoneId zone;

    public RaidConfig(FuryRaids plugin) {
        Map<String, FileConfiguration> loaded = new HashMap<>();
        for (String id : List.of("night-siege", "night-shield", "siege-beacon", "protection-hours", "night-alarm", "dangerous-night")) {
            loaded.put(id, plugin.getFiles().get("region/raid/" + id + ".yml").load());
        }
        files = Map.copyOf(loaded);
        zone = ZoneId.of(text("night-siege", "schedule.timezone"));
        LocalTime start = time("night-siege", "schedule.start");
        if (start.equals(time("night-siege", "schedule.end"))) throw new IllegalArgumentException("Начало и конец ночной осады совпадают");
        decimal("night-siege", "damage-multiplier", 0.01, 1);
        decimal("night-shield", "capacity", 1, 1000000);
        decimal("night-shield", "charge.restore", 0.01, 1000000);
        integer("night-shield", "charge.amount", 1, 2304);
        decimal("night-shield", "absorb-percent", 0, 100);
        integer("night-shield", "notification-cooldown-seconds", 1, 86400);
        material("night-shield", "charge.material", false);
        Material beacon = material("siege-beacon", "item.material", true);
        if (!Set.of(Material.OBSIDIAN, Material.CRYING_OBSIDIAN, Material.STONE, Material.END_STONE,
                Material.IRON_BLOCK, Material.GOLD_BLOCK, Material.DIAMOND_BLOCK, Material.EMERALD_BLOCK,
                Material.NETHERITE_BLOCK, Material.REINFORCED_DEEPSLATE).contains(beacon)) {
            throw new IllegalArgumentException("siege-beacon: используйте неподвижный декоративный блок из списка в YAML");
        }
        integer("siege-beacon", "activation-seconds", 1, 86400);
        integer("siege-beacon", "duration-seconds", 1, 86400);
        integer("siege-beacon", "cooldown-seconds", 1, 604800);
        decimal("siege-beacon", "range", 1, 256);
        decimal("siege-beacon", "protection-remaining-percent", 0, 100);
        integer("protection-hours", "duration-hours", 1, 12);
        integer("protection-hours", "change-cooldown-days", 1, 365);
        integer("protection-hours", "combat-lock-seconds", 1, 86400);
        integer("night-alarm", "duration-seconds", 1, 3600);
        decimal("night-alarm", "damage-multiplier", 0.01, 1);
        ZoneId.of(text("dangerous-night", "schedule.timezone"));
        DayOfWeek.valueOf(text("dangerous-night", "schedule.day").toUpperCase(Locale.ROOT));
        time("dangerous-night", "schedule.start");
        integer("dangerous-night", "schedule.duration-minutes", 1, 10080);
        decimal("dangerous-night", "damage-multiplier", 1, 100);
        material("dangerous-night", "trophy.material", false);
        for (int value : file("dangerous-night").getIntegerList("announcements.warning-minutes")) {
            if (value < 1 || value > 10080) throw new IllegalArgumentException("Некорректное время предупреждения опасной ночи");
        }
    }

    public FileConfiguration file(String id) {
        return files.get(id);
    }

    public boolean enabled(String id) {
        return file(id).getBoolean("enabled");
    }

    public String text(String id, String path) {
        return Objects.requireNonNull(file(id).getString(path), id + ": " + path);
    }

    public LocalTime time(String id, String path) {
        return LocalTime.parse(text(id, path));
    }

    public double number(String id, String path) {
        return file(id).getDouble(path);
    }

    public int count(String id, String path) {
        return file(id).getInt(path);
    }

    public Material material(String id, String path, boolean block) {
        Material value = Material.matchMaterial(text(id, path));
        if (value == null || value.isAir() || !value.isItem() || (block && (!value.isBlock() || value.hasGravity()))) {
            throw new IllegalArgumentException(id + ": неверный материал " + path);
        }
        return value;
    }

    private void decimal(String id, String path, double min, double max) {
        double value = number(id, path);
        if (!file(id).isSet(path) || !Double.isFinite(value) || value < min || value > max) {
            throw new IllegalArgumentException(id + ": неверное значение " + path);
        }
    }

    private void integer(String id, String path, int min, int max) {
        if (!file(id).isInt(path) || count(id, path) < min || count(id, path) > max) {
            throw new IllegalArgumentException(id + ": неверное значение " + path);
        }
    }
}
