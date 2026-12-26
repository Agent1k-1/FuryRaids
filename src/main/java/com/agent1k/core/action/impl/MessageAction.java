package com.agent1k.core.action.impl;

import com.agent1k.core.action.Action;
import com.agent1k.core.util.ColorUtil;
import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.NotNull;

public final class MessageAction implements Action {

    @Override
    public void send(@NotNull CommandSender sender, @NotNull String content) {
        sender.sendMessage(ColorUtil.component(content));
    }
}
