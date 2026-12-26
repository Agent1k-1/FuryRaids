package com.agent1k.core.action.impl;

import com.agent1k.core.action.Action;
import com.agent1k.core.util.ColorUtil;
import java.time.Duration;
import net.kyori.adventure.title.Title;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

public final class TitleAction implements Action {

    private static final int FADE_IN = 10;
    private static final int STAY = 40;
    private static final int FADE_OUT = 10;

    @Override
    public void send(@NotNull CommandSender sender, @NotNull String content) {
        if (!(sender instanceof Player player)) return;
        String[] parts = content.split("\\|", 2);
        player.showTitle(Title.title(ColorUtil.component(parts[0]),
                ColorUtil.component(parts.length > 1 ? parts[1] : ""),
                Title.Times.times(Duration.ofMillis(FADE_IN * 50L), Duration.ofMillis(STAY * 50L),
                        Duration.ofMillis(FADE_OUT * 50L))));
    }
}
