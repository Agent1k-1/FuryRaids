package com.agent1k.core.commands;

import com.agent1k.FuryRaids;
import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.NotNull;

public final class ReloadCMD extends SubCommand {

    private final String permission;

    public ReloadCMD(@NotNull FuryRaids plugin, Group group) {
        super(plugin, group);
        permission = group == Group.TNT ? "etnt.reload" : "eregionplus.admin.reload";
    }

    @Override
    @NotNull
    public String getName() {
        return "reload";
    }

    @Override
    @NotNull
    public String getPermission() {
        return permission;
    }

    @Override
    @NotNull
    public String[] getAliases() {
        return new String[]{"rl"};
    }

    @Override
    public void execute(@NotNull CommandSender sender, @NotNull String[] args) {
        plugin.reloadAll();
        send(sender, "reloaded");
    }
}
