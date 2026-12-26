package com.agent1k.core.gui;

import com.agent1k.core.raid.RaidManager;
import com.agent1k.core.region.data.RegionData;
import com.agent1k.core.gui.menu.MainMenu;
import com.agent1k.core.gui.click.ClickType;
import com.agent1k.core.action.ActionType;
import com.agent1k.core.util.ColorUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import org.jetbrains.annotations.NotNull;
import java.util.*;

public final class RaidGUI implements Listener {
    private final RaidManager raids;
    private Map<String, MainMenu> menus = Map.of();

    public RaidGUI(RaidManager raids) {
        this.raids = raids;
        reload();
    }

    public void reload() {
        Map<String, MainMenu> loaded = new HashMap<>();
        for (String id : List.of("night-shield", "protection-hours")) {
            loaded.put(id, MainMenu.from(raids.plugin().getFiles().get("region/menu/" + id + ".yml").load()));
        }
        closeAll();
        menus = Map.copyOf(loaded);
    }

    public RegionData context(Player player) {
        if (!(player.getOpenInventory().getTopInventory().getHolder() instanceof Holder holder)
                || !holder.player.equals(player.getUniqueId()) || menus.get(holder.menuId) != holder.menu) return null;
        RegionData region = raids.plugin().getRegionManager().byId(holder.regionId);
        return raids.canManage(player, region) ? region : null;
    }

    public void open(Player player, RegionData region, String id) {
        if (!raids.canManage(player, region)) { raids.message(player, "raid-owner-only"); return; }
        MainMenu menu = menus.get(id);
        if (menu == null) return;
        Holder holder = new Holder(player.getUniqueId(), region.getId(), id, menu);
        Inventory inventory = Bukkit.createInventory(holder, menu.size(), render(region, menu.name()));
        holder.inventory = inventory;
        for (var button : menu.items().values()) {
            ItemStack item = new ItemStack(button.material());
            var meta = item.getItemMeta();
            meta.setDisplayName(render(region, button.name()));
            meta.setLore(button.lore().stream().map(line -> render(region, line)).toList());
            item.setItemMeta(meta);
            inventory.setItem(button.slot(), item);
        }
        player.openInventory(inventory);
    }

    private String render(RegionData region, String text) {
        if (raids.plugin().getPapiHook() != null) text = raids.plugin().getPapiHook().apply(region, List.of(text)).getFirst();
        return ColorUtil.apply(text);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void click(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof Holder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || !player.getUniqueId().equals(holder.player)) return;
        ClickType click = ClickType.from(event.getClick());
        var button = holder.menu.items().get(event.getRawSlot());
        if (click == null || button == null) return;
        Bukkit.getScheduler().runTask(raids.plugin(), () -> {
            if (!player.isOnline() || player.getOpenInventory().getTopInventory() != top) return;
            RegionData region = context(player);
            if (region == null) { player.closeInventory(); return; }
            for (String action : button.actionsFor(click)) ActionType.dispatch(player, render(region, action));
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void drag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder) event.setCancelled(true);
    }

    public void closeAll() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder() instanceof Holder) player.closeInventory();
        }
    }

    private static final class Holder implements InventoryHolder {
        private final UUID player;
        private final String regionId;
        private final String menuId;
        private final MainMenu menu;
        private Inventory inventory;
        private Holder(UUID player, String regionId, String menuId, MainMenu menu) {
            this.player = player;
            this.regionId = regionId;
            this.menuId = menuId;
            this.menu = menu;
        }

        @Override
        public @NotNull
        Inventory getInventory() {
            return inventory;
        }
    }
}
