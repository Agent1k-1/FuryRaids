package com.agent1k.core.telegram;

import com.agent1k.FuryRaids;
import com.agent1k.core.action.ActionType;
import com.agent1k.core.config.telegram.TelegramConfig;
import com.agent1k.core.region.data.RegionData;
import com.agent1k.core.util.ColorUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class TelegramManager {
    private final FuryRaids plugin;
    private final TelegramConfig config;
    private final SecureRandom random = new SecureRandom();
    private final Map<UUID, Long> links = new HashMap<>();
    private final Map<String, PendingLink> codes = new HashMap<>();
    private final Map<UUID, String> playerCodes = new HashMap<>();
    private final Map<Long, Long> attempts = new HashMap<>();
    private final Map<String, Long> damageTimes = new HashMap<>();
    private final Set<UUID> busyPlayers = new HashSet<>();
    private final Set<Long> busyChats = new HashSet<>();
    private TelegramBot bot;
    private BukkitTask cleanup;
    private int generation;
    private boolean stopping;
    private long nextRenderWarning;

    public TelegramManager(FuryRaids plugin) {
        this.plugin = plugin;
        config = new TelegramConfig(plugin);
        links.putAll(plugin.loadTelegramLinks());
    }

    public TelegramConfig getConfig() {
        return config;
    }

    public void start() {
        if (!config.isEnabled()) return;
        if (!config.getToken().matches("[0-9]+:[A-Za-z0-9_-]{20,}")) {
            plugin.getLogger().warning("Telegram отключён: укажите корректный bot.token в region/telegram.yml.");
            return;
        }
        int session = ++generation;
        bot = new TelegramBot(config.getToken(), plugin.getLogger(), (chat, text) -> onMain(() -> {
            if (session == generation) receive(chat, text);
        }));
        bot.start();
        cleanup = Bukkit.getScheduler().runTaskTimer(plugin, this::cleanup, 1200L, 1200L);
    }

    public void reload() {
        config.reload();
        stopBot();
        start();
    }

    public void link(Player player) {
        UUID id = player.getUniqueId();
        if (busyPlayers.contains(id)) {
            config.send(player, "busy");
            return;
        }
        if (links.containsKey(id)) {
            config.send(player, "already-linked");
            return;
        }
        if (!config.isEnabled()) {
            config.send(player, "disabled");
            return;
        }
        if (bot == null || !bot.isReady()) {
            config.send(player, "unavailable");
            return;
        }
        cleanup();
        String code = playerCodes.get(id);
        if (code == null) {
            byte[] bytes = new byte[18];
            do {
                random.nextBytes(bytes);
                code = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
            } while (codes.containsKey(code));
            codes.put(code, new PendingLink(id, System.currentTimeMillis() + config.getCodeLifetime() * 1000L));
            playerCodes.put(id, code);
        }
        long seconds = Math.max(1L, (codes.get(code).expiresAt - System.currentTimeMillis() + 999L) / 1000L);
        config.send(player, "link", Map.of("region_bot", bot.getUsername(), "region_code", code,
                "region_seconds", String.valueOf(seconds), "region_link", "https://t.me/" + bot.getUsername() + "?start=" + code));
    }

    public void unlink(Player player) {
        UUID id = player.getUniqueId();
        if (busyPlayers.contains(id)) {
            config.send(player, "busy");
            return;
        }
        removeCode(id);
        Long chat = links.get(id);
        if (chat == null) {
            config.send(player, "not-linked");
            return;
        }
        busyPlayers.add(id);
        busyChats.add(chat);
        plugin.deleteTelegramLink(id).whenComplete((ignored, error) -> onMain(() -> {
            busyPlayers.remove(id);
            busyChats.remove(chat);
            if (error == null) {
                links.remove(id);
                if (bot != null) bot.discard(chat);
            } else plugin.getLogger().warning("Telegram: не удалось удалить привязку из базы данных.");
            Player online = Bukkit.getPlayer(id);
            if (online != null) config.send(online, error == null ? "unlinked" : "storage-error");
        }));
    }

    public void status(Player player) {
        Long chat = links.get(player.getUniqueId());
        if (chat == null) config.send(player, "not-linked");
        else config.send(player, "status-linked", Map.of("region_chat_id", String.valueOf(chat)));
    }

    private void receive(long chat, String text) {
        if (bot == null || !bot.isReady()) return;
        long now = System.currentTimeMillis();
        String[] parts = text.trim().split("\\s+", 2);
        String command = parts[0].split("@", 2)[0].toLowerCase(java.util.Locale.ROOT);
        boolean linkCommand = command.equals("/link") || command.equals("/start");
        PendingLink pending = linkCommand && parts.length == 2 ? codes.get(parts[1].trim()) : null;
        Long previous = attempts.put(chat, now);
        if (previous != null && now - previous < 3000L && pending == null) return;
        if (!linkCommand || parts.length < 2) {
            bot.send(chat, botText("start", Map.of()));
            return;
        }
        if (busyChats.contains(chat)) {
            bot.send(chat, botText("busy", Map.of()));
            return;
        }
        if (links.containsValue(chat)) {
            bot.send(chat, botText("already-linked", Map.of()));
            return;
        }
        if (pending == null || pending.expiresAt <= now) {
            if (pending != null) removeCode(pending.player);
            bot.send(chat, botText("invalid-code", Map.of()));
            return;
        }
        UUID id = pending.player;
        if (links.containsKey(id)) {
            removeCode(id);
            bot.send(chat, botText("already-linked", Map.of()));
            return;
        }
        if (busyPlayers.contains(id)) {
            bot.send(chat, botText("busy", Map.of()));
            return;
        }
        removeCode(id);
        busyPlayers.add(id);
        busyChats.add(chat);
        TelegramBot sessionBot = bot;
        plugin.saveTelegramLink(id, chat).whenComplete((ignored, error) -> onMain(() -> {
            busyPlayers.remove(id);
            busyChats.remove(chat);
            Player online = Bukkit.getPlayer(id);
            if (error == null) {
                links.put(id, chat);
                String name = Bukkit.getOfflinePlayer(id).getName();
                if (bot == sessionBot) bot.send(chat, botText("linked", Map.of("region_player", name == null ? id.toString() : name)));
                if (online != null) config.send(online, "linked");
            } else {
                plugin.getLogger().warning("Telegram: не удалось сохранить привязку в базе данных.");
                if (bot == sessionBot) bot.send(chat, botText("storage-error", Map.of()));
                if (online != null) config.send(online, "storage-error");
            }
        }));
    }

    public void raid(RegionData region, String event, Map<String, String> placeholders) {
        if (canNotify(event, region)) notifyRegion(event, region, placeholders);
    }

    public void damaged(RegionData region, int damage) {
        if (!canNotify("damage", region)) return;
        long now = System.currentTimeMillis();
        Long previous = damageTimes.get(region.getId());
        if (previous != null && now - previous < config.getDamageCooldown()) return;
        damageTimes.put(region.getId(), now);
        notifyRegion("damage", region, Map.of("region_damage", String.valueOf(damage)));
    }

    public void destroyed(RegionData region) {
        damageTimes.remove(region.getId());
        if (canNotify("destroyed", region)) notifyRegion("destroyed", region, Map.of());
    }

    public void repaired(RegionData region, double restore) {
        if (canNotify("repaired", region)) notifyRegion("repaired", region, Map.of("region_restore", java.math.BigDecimal.valueOf(restore).setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()));
    }

    private boolean canNotify(String event, RegionData region) {
        return config.isEnabled() && bot != null && bot.isReady() && config.notificationEnabled(event)
                && links.containsKey(region.getOwner()) && !busyPlayers.contains(region.getOwner());
    }

    private void notifyRegion(String event, RegionData region, Map<String, String> placeholders) {
        try {
            List<String> lines = config.lines("notifications." + event + ".message");
            if (plugin.getPapiHook() != null && plugin.getMessages().isPapiEnabled()) {
                lines = plugin.getPapiHook().apply(region, lines);
            }
            bot.send(links.get(region.getOwner()), plain(TelegramConfig.replace(String.join("\n", lines), placeholders)));
        } catch (RuntimeException e) {
            long now = System.currentTimeMillis();
            if (now >= nextRenderWarning) {
                nextRenderWarning = now + 60000L;
                plugin.getLogger().warning("Telegram: не удалось подготовить уведомление. Проверьте плейсхолдеры в region/telegram.yml.");
            }
        }
    }

    private String botText(String key, Map<String, String> placeholders) {
        return plain(TelegramConfig.replace(String.join("\n", config.lines("messages.bot." + key)), placeholders));
    }

    private String plain(String text) {
        return ColorUtil.strip(ActionType.stripPrefix(text));
    }

    private void removeCode(UUID player) {
        String code = playerCodes.remove(player);
        if (code != null) codes.remove(code);
    }

    private void cleanup() {
        long now = System.currentTimeMillis();
        codes.entrySet().removeIf(entry -> {
            if (entry.getValue().expiresAt > now) return false;
            playerCodes.remove(entry.getValue().player, entry.getKey());
            return true;
        });
        attempts.entrySet().removeIf(entry -> now - entry.getValue() >= 60000L);
        damageTimes.entrySet().removeIf(entry -> now - entry.getValue() >= config.getDamageCooldown());
    }

    private void onMain(Runnable task) {
        if (!plugin.isEnabled()) return;
        try {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!stopping) task.run();
            });
        } catch (org.bukkit.plugin.IllegalPluginAccessException ignored) { }
    }

    private void stopBot() {
        generation++;
        if (bot != null) bot.stop();
        bot = null;
        if (cleanup != null) cleanup.cancel();
        cleanup = null;
        codes.clear();
        playerCodes.clear();
        attempts.clear();
        damageTimes.clear();
    }

    public void shutdown() {
        stopping = true;
        stopBot();
    }

    private record PendingLink(UUID player, long expiresAt) { }
}
