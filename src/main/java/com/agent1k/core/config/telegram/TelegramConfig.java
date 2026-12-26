package com.agent1k.core.config.telegram;

import com.agent1k.FuryRaids;
import com.agent1k.core.file.AbstractFileConfig;
import com.agent1k.core.action.ActionType;
import com.agent1k.core.util.ColorUtil;
import me.clip.placeholderapi.PlaceholderAPI;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Map;

public final class TelegramConfig extends AbstractFileConfig {
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.builder()
            .character('\u00a7').hexColors().useUnusualXRepeatedCharacterHexFormat().build();
    private boolean enabled;
    private String token;
    private int codeLifetime;
    private long damageCooldown;

    public TelegramConfig(FuryRaids plugin) {
        super(plugin, "region/telegram.yml");
        load();
    }

    @Override
    protected void onLoad() {
        enabled = config.getBoolean("enabled");
        token = config.getString("bot.token").trim();
        codeLifetime = Math.clamp(config.getInt("link.code-lifetime-seconds"), 30, 3600);
        damageCooldown = Math.clamp(config.getLong("notifications.damage.cooldown-seconds"), 1, 86400) * 1000L;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public String getToken() {
        return token;
    }

    public int getCodeLifetime() {
        return codeLifetime;
    }

    public long getDamageCooldown() {
        return damageCooldown;
    }

    public boolean notificationEnabled(String event) {
        return config.getBoolean("notifications." + event + ".enabled");
    }

    public List<String> lines(String path) {
        Object value = config.get(path);
        return value instanceof String text ? List.of(text) : config.getStringList(path);
    }

    public void send(CommandSender sender, String key) {
        send(sender, key, Map.of());
    }

    public void send(CommandSender sender, String key, Map<String, String> placeholders) {
        for (String line : lines("messages.minecraft." + key)) {
            String text = replace(line, placeholders);
            if (sender instanceof Player player && plugin.getMessages().isPapiEnabled()) {
                text = PlaceholderAPI.setPlaceholders(player, text);
            }
            if (sender instanceof Player player && key.equals("link") && sendLink(player, text, placeholders)) continue;
            ActionType.dispatch(sender, text);
        }
    }

    private boolean sendLink(Player player, String text, Map<String, String> placeholders) {
        for (ActionType action : ActionType.values()) {
            if (text.startsWith(action.getPrefix()) && action != ActionType.MESSAGE) return false;
        }
        String code = placeholders.get("region_code");
        String link = placeholders.get("region_link");
        String username = placeholders.get("region_bot");
        ClickEvent click;
        if (link != null && !link.isEmpty() && text.contains(link)) {
            click = ClickEvent.openUrl(link);
        } else if (code != null && !code.isEmpty() && text.contains(code)) {
            click = ClickEvent.copyToClipboard("/link " + code);
        } else if (link != null && username != null && !username.isEmpty() && text.contains("@" + username)) {
            click = ClickEvent.openUrl(link);
        } else {
            return false;
        }
        player.sendMessage(LEGACY.deserialize(ColorUtil.apply(ActionType.stripPrefix(text))).clickEvent(click));
        return true;
    }

    public static String replace(String text, Map<String, String> placeholders) {
        for (var entry : placeholders.entrySet()) text = text.replace("%" + entry.getKey() + "%", entry.getValue());
        return text;
    }
}
