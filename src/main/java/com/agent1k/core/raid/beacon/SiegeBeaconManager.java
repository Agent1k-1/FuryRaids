package com.agent1k.core.raid.beacon;

import com.agent1k.core.raid.RaidManager;
import com.agent1k.core.region.data.RegionData;
import com.agent1k.core.util.ColorUtil;
import com.google.gson.Gson;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import java.time.Instant;
import java.util.*;

public final class SiegeBeaconManager implements Listener {
    private static final Gson JSON = new Gson();
    private final RaidManager raids;
    private final Map<String, SiegeBeaconData> devices = new HashMap<>();
    private final Map<String, SiegeBeaconData> positions = new HashMap<>();
    private final NamespacedKey key;
    private long nextWarning;

    public SiegeBeaconManager(RaidManager raids, Map<String, String> stored) {
        this.raids = raids;
        key = new NamespacedKey(raids.plugin(), "siege_beacon");
        stored.forEach((id, text) -> {
            if (id.equals("dangerous-night")) return;
            SiegeBeaconData data = JSON.fromJson(text, SiegeBeaconData.class);
            if (data == null || !id.equals(data.id) || data.regionId == null || data.world == null
                    || Material.matchMaterial(data.material) == null) throw new IllegalArgumentException("Некорректный осадный маяк: " + id);
            devices.put(id, data);
            if (!data.cleared) positions.put(position(data.world, data.x, data.y, data.z), data);
        });
    }

    public ItemStack item(int amount) {
        var c = raids.config();
        ItemStack item = new ItemStack(c.material("siege-beacon", "item.material", true), amount);
        var meta = item.getItemMeta();
        meta.setDisplayName(ColorUtil.apply(c.text("siege-beacon", "item.name")));
        meta.setLore(c.file("siege-beacon").getStringList("item.lore").stream().map(ColorUtil::apply).toList());
        meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    public boolean isItem(ItemStack item) {
        return item != null && item.hasItemMeta() && item.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    public boolean reserved(Block block) {
        return at(block) != null;
    }

    private SiegeBeaconData at(Block block) {
        return positions.get(position(block.getWorld().getName(), block.getX(), block.getY(), block.getZ()));
    }

    private String position(String world, int x, int y, int z) {
        return world + ":" + x + ":" + y + ":" + z;
    }

    public boolean hasLive(RegionData region, Instant now) {
        return devices.values().stream().anyMatch(d -> d.regionId.equals(region.getId()) && !d.retired && d.expiresAt > now.toEpochMilli());
    }

    public boolean weakens(RegionData region, Instant now) {
        if (!raids.config().enabled("siege-beacon")) return false;
        return devices.values().stream().anyMatch(d -> d.regionId.equals(region.getId()) && !d.retired && d.activeAt <= now.toEpochMilli()
                && d.expiresAt > now.toEpochMilli() && physical(d));
    }

    private boolean physical(SiegeBeaconData d) {
        World world = Bukkit.getWorld(d.world);
        return world != null && world.isChunkLoaded(d.x >> 4, d.z >> 4)
                && world.getBlockAt(d.x, d.y, d.z).getType().name().equals(d.material);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void place(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || !isItem(event.getItem())) return;
        event.setCancelled(true);
        Player player = event.getPlayer();
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (!player.hasPermission("eregionplus.raid.beacon")) { raids.message(player, "no-permission"); return; }
        var c = raids.config();
        if (!c.enabled("siege-beacon")) { raids.message(player, "raid-disabled"); return; }
        Block target = event.getClickedBlock().getRelative(event.getBlockFace());
        if (!target.getType().isAir() || target.getY() < target.getWorld().getMinHeight() || target.getY() >= target.getWorld().getMaxHeight()
                || reserved(target) || raids.plugin().getRegionManager().at(target.getLocation()) != null
                || !raids.plugin().getWorldGuardHook().canBuild(player, target.getLocation())) {
            raids.message(player, "raid-beacon-place-denied"); return;
        }
        Instant now = Instant.now();
        if (raids.dangerous().active(now)) { raids.message(player, "raid-beacon-no-target"); return; }
        double max = c.number("siege-beacon", "range");
        RegionData nearest = null;
        double distance = max * max;
        for (RegionData r : raids.plugin().getRegionManager().all()) {
            if (!r.getWorld().equals(target.getWorld().getName()) || r.isOwnerOrMember(player.getUniqueId())
                    || r.getMaxDurability() <= 0 || !raids.siege().active(r, now)) continue;
            double d = target.getLocation().add(0.5, 0.5, 0.5).distanceSquared(new Location(target.getWorld(), r.getX() + 0.5, r.getY() + 0.5, r.getZ() + 0.5));
            if (d <= distance) { distance = d; nearest = r; }
        }
        if (nearest == null) { raids.message(player, "raid-beacon-no-target"); return; }
        RegionData region = nearest;
        if (devices.values().stream().anyMatch(d -> d.regionId.equals(region.getId()) && d.cooldownUntil > now.toEpochMilli())) {
            raids.message(player, "raid-beacon-cooldown"); return;
        }
        long activeAt = now.toEpochMilli() + c.count("siege-beacon", "activation-seconds") * 1000L;
        long expiresAt = Math.min(activeAt + c.count("siege-beacon", "duration-seconds") * 1000L, raids.siege().window(region, now).end().toEpochMilli());
        if (expiresAt <= activeAt) { raids.message(player, "raid-beacon-too-late"); return; }
        var old = target.getState();
        Material material = c.material("siege-beacon", "item.material", true);
        target.setType(material, false);
        BlockPlaceEvent place = new BlockPlaceEvent(target, old, event.getClickedBlock(), event.getItem(), player, true, EquipmentSlot.HAND);
        Bukkit.getPluginManager().callEvent(place);
        if (place.isCancelled() || !place.canBuild() || target.getType() != material) {
            old.update(true, false); raids.message(player, "raid-beacon-place-denied"); return;
        }
        SiegeBeaconData d = new SiegeBeaconData();
        d.id = UUID.randomUUID().toString();
        d.regionId = region.getId();
        d.world = region.getWorld();
        d.x = target.getX();
        d.y = target.getY();
        d.z = target.getZ();
        d.material = material.name();
        d.activeAt = activeAt;
        d.expiresAt = expiresAt;
        d.cooldownUntil = expiresAt + c.count("siege-beacon", "cooldown-seconds") * 1000L;
        if (!save(d)) { old.update(true, false); raids.message(player, "error-region-storage"); return; }
        devices.put(d.id, d);
        positions.put(position(d.world, d.x, d.y, d.z), d);
        ItemStack held = player.getInventory().getItemInMainHand();
        held.setAmount(held.getAmount() - 1);
        player.getInventory().setItemInMainHand(held);
        raids.message(player, "raid-beacon-placed");
        raids.owner(region, "raid-beacon-warning", Map.of("seconds", String.valueOf(c.count("siege-beacon", "activation-seconds"))));
        raids.telegram(region, "raid-beacon-placed", Map.of("region_beacon_seconds", String.valueOf(c.count("siege-beacon", "activation-seconds")),
                "region_beacon_x_y_z", d.x + ", " + d.y + ", " + d.z));
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void breakDevice(BlockBreakEvent event) {
        SiegeBeaconData d = at(event.getBlock());
        if (d == null) return;
        event.setCancelled(true);
        RegionData region = raids.plugin().getRegionManager().byId(d.regionId);
        if (!event.getPlayer().hasPermission("eregionplus.admin") && (region == null || !region.isOwnerOrMember(event.getPlayer().getUniqueId()))) {
            raids.message(event.getPlayer(), "raid-beacon-defenders-only"); return;
        }
        if (!retire(d, "raid-beacon-destroyed")) raids.message(event.getPlayer(), "error-region-storage");
    }

    private boolean retire(SiegeBeaconData d, String notification) {
        if (!d.retired) {
            d.retired = true;
            if (!save(d)) { d.retired = false; return false; }
            RegionData region = raids.plugin().getRegionManager().byId(d.regionId);
            if (region != null) {
                raids.owner(region, notification, Map.of());
                raids.telegram(region, notification, Map.of());
            }
        }
        clear(d);
        return true;
    }

    private void clear(SiegeBeaconData d) {
        if (d.cleared) return;
        World world = Bukkit.getWorld(d.world);
        if (world == null || !world.isChunkLoaded(d.x >> 4, d.z >> 4)) return;
        Block block = world.getBlockAt(d.x, d.y, d.z);
        if (block.getType().name().equals(d.material)) block.setType(Material.AIR, false);
        d.cleared = true;
        if (!save(d)) d.cleared = false;
        else positions.remove(position(d.world, d.x, d.y, d.z), d);
    }

    public void tick(Instant now) {
        for (SiegeBeaconData d : new ArrayList<>(devices.values())) {
            RegionData region = raids.plugin().getRegionManager().byId(d.regionId);
            if (!d.retired && (!raids.config().enabled("siege-beacon") || region == null || now.toEpochMilli() >= d.expiresAt
                    || !raids.siege().active(region, now) || (loaded(d) && !physical(d)))) {
                retire(d, "raid-beacon-expired");
            }
            if (d.retired) {
                clear(d);
                if (d.cleared && now.toEpochMilli() >= d.cooldownUntil) {
                    try { raids.plugin().deleteRaidDevice(d.id).join(); devices.remove(d.id); positions.remove(position(d.world, d.x, d.y, d.z), d); }
                    catch (RuntimeException e) { warn(); }
                }
            } else if (!d.announced && d.activeAt <= now.toEpochMilli() && region != null && physical(d)) {
                d.announced = true;
                if (!save(d)) { d.announced = false; continue; }
                raids.owner(region, "raid-beacon-active", Map.of());
                raids.telegram(region, "raid-beacon-active", Map.of());
            }
        }
    }

    private boolean loaded(SiegeBeaconData d) {
        World w = Bukkit.getWorld(d.world);
        return w != null && w.isChunkLoaded(d.x >> 4, d.z >> 4);
    }

    private boolean save(SiegeBeaconData d) {
        try { raids.plugin().saveRaidDevice(d.id, JSON.toJson(d)).join(); return true; }
        catch (RuntimeException e) { warn(); return false; }
    }

    private void warn() {
        if (System.currentTimeMillis() >= nextWarning) { nextWarning = System.currentTimeMillis() + 60000; raids.plugin().getLogger().warning("Не удалось сохранить состояние осадного маяка."); }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void reserve(BlockPlaceEvent e) {
        if (reserved(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void explode(EntityExplodeEvent e) {
        e.blockList().removeIf(this::reserved);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void explode(BlockExplodeEvent e) {
        e.blockList().removeIf(this::reserved);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void piston(BlockPistonExtendEvent e) {
        if (e.getBlocks().stream().anyMatch(b -> reserved(b) || reserved(b.getRelative(e.getDirection())))) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void piston(BlockPistonRetractEvent e) {
        if (e.getBlocks().stream().anyMatch(b -> reserved(b) || reserved(b.getRelative(e.getDirection())))) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void flow(BlockFromToEvent e) {
        if (reserved(e.getToBlock()) || reserved(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void burn(BlockBurnEvent e) {
        if (reserved(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void entityChange(org.bukkit.event.entity.EntityChangeBlockEvent e) {
        if (reserved(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void interact(PlayerInteractEvent e) {
        if (e.getClickedBlock() != null && reserved(e.getClickedBlock())) e.setUseInteractedBlock(Event.Result.DENY);
    }
}
