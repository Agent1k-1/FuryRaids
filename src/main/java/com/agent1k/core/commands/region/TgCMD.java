package com.agent1k.core.commands.region;

import com.agent1k.FuryRaids;
import com.agent1k.core.commands.SubCommand;
import com.agent1k.core.telegram.TelegramManager;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Locale;

public final class TgCMD extends SubCommand {
    public TgCMD(FuryRaids plugin) {
        super(plugin);
    }

    @Override
    public @NotNull
    String getName() {
        return "tg";
    }

    @Override
    public @NotNull
    String getPermission() {
        return "eregionplus.tg";
    }

    @Override
    public @NotNull
    String[] getAliases() {
        return new String[]{"telegram"};
    }

    @Override
    public void execute(@NotNull CommandSender sender, @NotNull String[] args) {
        TelegramManager telegram = plugin.getTelegram();
        if (telegram == null) return;
        if (!(sender instanceof Player player)) {
            telegram.getConfig().send(sender, "player-only");
            return;
        }
        if (args.length == 0 || args.length > 1) {
            telegram.getConfig().send(player, "help");
            return;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "link" -> telegram.link(player);
            case "unlink" -> telegram.unlink(player);
            case "status" -> telegram.status(player);
            default -> telegram.getConfig().send(player, "help");
        }
    }

    @Override
    public @NotNull
    List<String> tabComplete(@NotNull CommandSender sender, @NotNull String[] args) {
        if (args.length != 1) return List.of();
        String prefix = args[0].toLowerCase(Locale.ROOT);
        return List.of("link", "unlink", "status").stream().filter(value -> value.startsWith(prefix)).toList();
    }
}
