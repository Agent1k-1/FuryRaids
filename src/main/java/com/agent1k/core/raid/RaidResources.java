package com.agent1k.core.raid;

import com.agent1k.FuryRaids;
import org.bukkit.configuration.file.YamlConfiguration;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class RaidResources {
    private static final java.util.regex.Pattern HELP_COMMAND = java.util.regex.Pattern.compile("/ps\\s+(?:admin\\s+)?raid\\s+\\w+", java.util.regex.Pattern.CASE_INSENSITIVE);
    private RaidResources() {
    }

    public static void install(FuryRaids plugin) {
        for (String path : List.of("region/messages.yml", "region/telegram.yml", "region/menu/menu.yml")) {
            var loader = plugin.getFiles().get(path);
            var config = loader.getConfig();
            var defaults = defaults(plugin, path);
            boolean changed = false;
            if (path.endsWith("menu/menu.yml")) {
                String button = "menu-settings.night-shield";
                if (!defaults.isConfigurationSection(button)) continue;
                if (config.contains(button)) continue;
                Set<Integer> occupied = new HashSet<>();
                var settings = config.getConfigurationSection("menu-settings");
                if (settings == null) continue;
                for (String id : settings.getKeys(false)) occupied.add(settings.getInt(id + ".slot"));
                int slot = defaults.getInt(button + ".slot");
                if (occupied.contains(slot) || slot >= config.getInt("size")) {
                    slot = -1;
                    for (int i = 0; i < config.getInt("size"); i++) if (!occupied.contains(i)) { slot = i; break; }
                }
                if (slot < 0) {
                    plugin.getLogger().warning("В меню региона нет места для ночного щита. Используйте /ps raid shield.");
                    continue;
                }
                for (var entry : defaults.getConfigurationSection(button).getValues(true).entrySet()) {
                    if (!(entry.getValue() instanceof org.bukkit.configuration.ConfigurationSection)) config.set(button + "." + entry.getKey(), entry.getValue());
                }
                config.set(button + ".slot", slot);
                changed = true;
            } else {
                for (var entry : defaults.getValues(true).entrySet()) {
                    String key = entry.getKey();
                    boolean raid = key.startsWith("messages.raid-") || key.startsWith("messages.night-siege-")
                            || key.startsWith("messages.dangerous-night-") || key.startsWith("placeholder.raid-") || key.startsWith("notifications.raid-");
                    if (raid && !(entry.getValue() instanceof org.bukkit.configuration.ConfigurationSection) && !config.contains(key)) {
                        config.set(key, entry.getValue());
                        changed = true;
                    }
                }
            }
            if (path.equals("region/messages.yml")) changed |= updateHelp(config, defaults);
            if (changed) loader.save();
        }
    }

    private static boolean updateHelp(org.bukkit.configuration.file.FileConfiguration config, YamlConfiguration defaults) {
        boolean changed = false;
        for (String path : List.of("messages.ps-help", "messages.ps-admin-help")) {
            List<String> lines = new ArrayList<>(config.getStringList(path));
            for (String line : defaults.getStringList(path)) {
                var command = HELP_COMMAND.matcher(line);
                if (!command.find()) continue;
                String name = command.group();
                boolean present = lines.stream().anyMatch(existing -> {
                    var matcher = HELP_COMMAND.matcher(existing);
                    return matcher.find() && matcher.group().equalsIgnoreCase(name);
                });
                if (present) continue;
                int index = lines.size();
                while (index > 0 && lines.get(index - 1).isBlank()) index--;
                lines.add(index, line);
                changed = true;
            }
            if (!lines.equals(config.getStringList(path))) config.set(path, lines);
        }
        return changed;
    }

    private static YamlConfiguration defaults(FuryRaids plugin, String path) {
        try (var stream = plugin.getResource(path)) {
            if (stream == null) throw new IllegalStateException("Отсутствует ресурс " + path);
            YamlConfiguration config = new YamlConfiguration();
            config.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
            return config;
        } catch (Exception e) { throw new IllegalStateException("Не удалось прочитать ресурс " + path, e); }
    }
}
