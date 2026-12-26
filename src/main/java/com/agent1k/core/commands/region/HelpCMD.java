package com.agent1k.core.commands.region;

import com.agent1k.FuryRaids;
import com.agent1k.core.commands.SubCommand;
import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.NotNull;

public final class HelpCMD extends SubCommand {

    public HelpCMD(@NotNull FuryRaids plugin) {
        super(plugin);
    }

    @Override
    @NotNull
    public String getName() {
        return "help";
    }

    @Override
    @NotNull
    public String getPermission() {
        return "eregionplus.player";
    }

    @Override
    @NotNull
    public String[] getAliases() {
        return new String[]{"?", "хелп"};
    }

    @Override
    public void execute(@NotNull CommandSender sender, @NotNull String[] args) {
        send(sender, "ps-help");
    }
}
