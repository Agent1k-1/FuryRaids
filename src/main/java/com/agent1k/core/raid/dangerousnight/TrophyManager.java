package com.agent1k.core.raid.dangerousnight;

import com.agent1k.core.raid.RaidManager;
import com.agent1k.core.region.data.RegionData;
import com.agent1k.core.util.ColorUtil;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import java.time.*;
import java.time.format.DateTimeFormatter;

public final class TrophyManager {
    private final RaidManager raids;
    public TrophyManager(RaidManager raids) {
        this.raids = raids;
    }

    public void drop(RegionData region, Block block) {
        var config = raids.config();
        if (!config.file("dangerous-night").getBoolean("trophy.enabled")) return;
        ItemStack item = new ItemStack(config.material("dangerous-night", "trophy.material", false));
        var meta = item.getItemMeta();
        String owner = Bukkit.getOfflinePlayer(region.getOwner()).getName();
        String name = owner == null ? region.getOwner().toString() : owner;
        String date = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm").format(Instant.now().atZone(config.zone));
        java.util.function.UnaryOperator<String> render = text -> ColorUtil.apply(text.replace("%owner%", name)
                .replace("%type%", String.valueOf(region.getTypeId())).replace("%date%", date));
        meta.setDisplayName(render.apply(config.text("dangerous-night", "trophy.name")));
        meta.setLore(config.file("dangerous-night").getStringList("trophy.lore").stream().map(render).toList());
        meta.getPersistentDataContainer().set(new NamespacedKey(raids.plugin(), "raid_trophy"), PersistentDataType.STRING, region.getId());
        item.setItemMeta(meta);
        block.getWorld().dropItemNaturally(block.getLocation().add(0.5, 0.5, 0.5), item);
    }
}
