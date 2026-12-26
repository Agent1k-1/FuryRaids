package com.agent1k.core.action;

import com.agent1k.core.action.impl.ActionBarAction;
import com.agent1k.core.action.impl.MessageAction;
import com.agent1k.core.action.impl.SoundAction;
import com.agent1k.core.action.impl.TitleAction;
import com.agent1k.core.action.impl.CloseAction;
import com.agent1k.core.action.impl.CommandAction;
import com.agent1k.core.action.impl.ConsoleAction;
import com.agent1k.core.action.impl.AddMemberAction;
import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.NotNull;

import java.util.List;

public enum ActionType {

    MESSAGE("[message]", new MessageAction()),
    ACTIONBAR("[actionbar]", new ActionBarAction()),
    TITLE("[title]", new TitleAction()),
    SOUND("[sound]", new SoundAction()),
    CLOSE("[close]", new CloseAction()),
    COMMAND("[command]", new CommandAction()),
    CONSOLE("[console]", new ConsoleAction()),
    ADD_MEMBER("[add-member]", new AddMemberAction()),
    OPEN_SHIELD("[open-shield]", new com.agent1k.core.action.impl.RaidAction("open-shield")),
    CHARGE_SHIELD("[charge-shield]", new com.agent1k.core.action.impl.RaidAction("charge-shield")),
    OPEN_HOURS("[open-protection-hours]", new com.agent1k.core.action.impl.RaidAction("open-protection-hours")),
    SET_HOUR("[set-protection-hour]", new com.agent1k.core.action.impl.RaidAction("set-protection-hour")),
    OPEN_REGION("[open-region]", new com.agent1k.core.action.impl.RaidAction("open-region"));

    public static final List<ActionType> TNT = List.of(MESSAGE, ACTIONBAR, TITLE, SOUND);
    private static final List<ActionType> ALL = List.of(values());

    private final String prefix;
    private final Action action;

    ActionType(@NotNull String prefix, @NotNull Action action) {
        this.prefix = prefix;
        this.action = action;
    }

    @NotNull
    public String getPrefix() {
        return prefix;
    }

    @NotNull
    public Action getAction() {
        return action;
    }

    public static void dispatch(@NotNull CommandSender sender, @NotNull String rawLine) {
        dispatch(sender, rawLine, ALL);
    }

    private static void dispatch(CommandSender sender, String rawLine, List<ActionType> allowed) {
        if (rawLine.isEmpty()) {
            sender.sendMessage("");
            return;
        }
        for (ActionType type : allowed) {
            if (rawLine.startsWith(type.prefix)) {
                type.action.send(sender, rawLine.substring(type.prefix.length()).stripLeading());
                return;
            }
        }
        MESSAGE.action.send(sender, rawLine);
    }

    public static void dispatchAll(@NotNull CommandSender sender, @NotNull List<String> lines) {
        dispatchAll(sender, lines, ALL);
    }

    public static void dispatchAll(CommandSender sender, List<String> lines, List<ActionType> allowed) {
        for (String line : lines) dispatch(sender, line, allowed);
    }

    @NotNull
    public static String stripPrefix(@NotNull String rawLine) {
        return stripPrefix(rawLine, ALL);
    }

    public static String stripPrefix(String rawLine, List<ActionType> allowed) {
        for (ActionType type : allowed) {
            if (rawLine.startsWith(type.prefix)) {
                return rawLine.substring(type.prefix.length()).stripLeading();
            }
        }
        return rawLine;
    }
}
