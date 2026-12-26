package com.agent1k.core.action.impl;

import com.agent1k.core.action.Action;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

public final class CloseAction implements Action {
    @Override
    public void send(@NotNull CommandSender sender, @NotNull String content) {
        if (sender instanceof Player player) player.closeInventory();
    }
}
