package com.agent1k.core.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

import java.util.regex.Pattern;

public final class ColorUtil {
    private static final Pattern HEX = Pattern.compile("&#([a-fA-F0-9]{6})");
    private static final Pattern CODE = Pattern.compile("&([0-9a-fk-orxA-FK-ORX])");

    private ColorUtil() {
    }

    public static String apply(String input) {
        String expanded = HEX.matcher(input).replaceAll(match -> {
            StringBuilder hex = new StringBuilder("§x");
            for (char digit : match.group(1).toCharArray()) hex.append('§').append(digit);
            return hex.toString();
        });
        return CODE.matcher(expanded).replaceAll(match -> "§" + Character.toLowerCase(match.group(1).charAt(0)));
    }

    public static Component component(String input) {
        return LegacyComponentSerializer.legacySection().deserialize(apply(input));
    }

    public static String strip(String input) {
        return PlainTextComponentSerializer.plainText().serialize(component(input));
    }
}
