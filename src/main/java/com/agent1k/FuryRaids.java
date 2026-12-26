package com.agent1k;

import com.agent1k.core.raid.RaidResources;
import com.agent1k.core.hook.TntPAPIHook;
import com.agent1k.core.util.TntItemUtil;
import com.agent1k.core.config.tnt.TntMessagesConfig;
import com.agent1k.core.raid.RaidManager;
import com.agent1k.api.FuryRaidsAPI;
import com.agent1k.api.FuryRaidsProvider;
import com.agent1k.api.internal.APIImpl;
import com.agent1k.core.commands.PSCommand;
import com.agent1k.core.config.region.BlockConfig;
import com.agent1k.core.config.region.RegionMessagesConfig;
import com.agent1k.core.config.DatabaseConfig;
import com.agent1k.core.database.SQLite;
import com.agent1k.core.database.MySQL;
import com.agent1k.core.region.data.RegionData;
import com.agent1k.core.database.AbstractDatabase;
import com.agent1k.core.region.view.ViewSettings;
import com.agent1k.core.gui.RegionGUI;
import com.agent1k.core.gui.menu.MenuLoader;
import com.agent1k.core.file.FolderLoader;
import com.agent1k.core.region.manager.CoreManager;
import com.agent1k.core.hologram.HologramManager;
import com.agent1k.core.hook.RegionPAPIHook;
import com.agent1k.core.hook.WorldGuardHook;
import com.agent1k.core.region.listener.AccessListener;
import com.agent1k.core.region.listener.ChestListener;
import com.agent1k.core.region.listener.ExplosionListener;
import com.agent1k.core.region.listener.FlagProtectionListener;
import com.agent1k.core.region.listener.MechanicsListener;
import com.agent1k.core.region.listener.RegionBlockListener;
import com.agent1k.core.region.listener.WorldSyncListener;
import com.agent1k.core.region.manager.RegionManager;
import com.agent1k.core.region.manager.RegionMemberInputManager;
import com.agent1k.core.region.manager.RegionViewManager;
import com.agent1k.core.telegram.TelegramManager;
import com.agent1k.core.util.RegionItemUtil;
import com.agent1k.core.tnt.TntBlockTracker;
import com.agent1k.core.tnt.TntRegistry;
import com.agent1k.core.commands.TntCommand;
import com.agent1k.core.config.tnt.TntConfig;
import com.agent1k.core.tnt.listener.BreakListener;
import com.agent1k.core.tnt.listener.InteractListener;
import com.agent1k.core.tnt.listener.PlacementListener;
import com.agent1k.core.tnt.listener.PrimeListener;
import org.bukkit.Bukkit;
import org.bukkit.event.Listener;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import org.bukkit.configuration.file.FileConfiguration;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;

public final class FuryRaids extends JavaPlugin {

    private static FuryRaids instance;
    private FolderLoader files;
    private CoreManager cores;
    private TelegramManager telegram;
    private RaidManager raids;

    private RegionMessagesConfig messages;
    private BlockConfig blocks;
    private DatabaseConfig databaseConfig;
    private DatabaseConfig.Settings databaseSettings;
    private AbstractDatabase database;
    private RegionManager regionManager;
    private RegionItemUtil items;
    private WorldGuardHook worldGuardHook;
    private RegionPAPIHook papiHook;
    private FuryRaidsAPI api;
    private RegionViewManager regionViews;
    private MenuLoader menuLoader;
    private RegionGUI regionGUI;
    private RegionMemberInputManager memberInputs;
    private HologramManager holograms;
    private TntMessagesConfig tntMessages;
    private TntConfig tntConfig;
    private TntRegistry tntRegistry;
    private TntItemUtil tntItems;
    private TntBlockTracker tntTracker;
    private TntPAPIHook tntPapiHook;

    @Override
    public void onEnable() {
        instance = this;
        try {
            getFiles().loadAll();
            RaidResources.install(this);
            if (ViewSettings.installDefaults(getConfig(), "view")) saveConfig();
            worldGuardHook = new WorldGuardHook(this);
            worldGuardHook.verify();
            if (!worldGuardHook.isPresent()) return;
            enableRegions();
            enableTnt();

            if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
                papiHook = new RegionPAPIHook(this);
                papiHook.register();
                tntPapiHook = new TntPAPIHook(this);
                tntPapiHook.register();
                getLogger().info("PlaceholderAPI подключён: плейсхолдеры регионов и TNT зарегистрированы.");
            }

            telegram = new TelegramManager(this);
            telegram.start();
            raids = new RaidManager(this);
            raids.start();
            holograms = new HologramManager(this);
            registerListeners(holograms);
            holograms.start();
            getLogger().info("FuryRaids запущен. Системы регионов и TNT подключены.");
        } catch (RuntimeException | LinkageError e) {
            getLogger().log(Level.SEVERE, "Не удалось запустить FuryRaids. Плагин отключён.", e);
            Bukkit.getPluginManager().disablePlugin(this);
        }
    }

    private void enableRegions() {
        messages = new RegionMessagesConfig(this);
        blocks = new BlockConfig(this);
        items = new RegionItemUtil(this);
        databaseConfig = new DatabaseConfig(this);
        databaseSettings = databaseConfig.getSettings();
        database = switch (databaseSettings.type()) {
            case SQLITE -> new SQLite(this, databaseSettings);
            case MYSQL -> new MySQL(this, databaseSettings);
        };
        database.init();
        regionManager = new RegionManager(this);
        regionManager.loadAll();
        regionManager.syncWorldGuard();
        cores = new CoreManager(this);
        regionViews = new RegionViewManager(this);
        menuLoader = new MenuLoader(this);
        menuLoader.reload();
        regionGUI = new RegionGUI(this);
        memberInputs = new RegionMemberInputManager(this);

        registerListeners(
                new RegionBlockListener(this),
                new AccessListener(this),
                new ChestListener(this),
                new ExplosionListener(this),
                new MechanicsListener(this),
                new WorldSyncListener(this),
                new FlagProtectionListener(this),
                cores,
                regionViews,
                regionGUI,
                memberInputs
        );

        PSCommand command = new PSCommand(this);
        var ps = getCommand("ps");
        if (ps == null) throw new IllegalStateException("Команда ps отсутствует в plugin.yml");
        ps.setExecutor(command);
        ps.setTabCompleter(command);

        api = new APIImpl(this);
        FuryRaidsProvider.register(api);
        Bukkit.getServicesManager().register(FuryRaidsAPI.class, api, this, ServicePriority.Normal);
        Bukkit.getScheduler().runTaskTimer(this, regionManager::syncWorldGuard, 1200L, 1200L);
    }

    private void enableTnt() {
        tntMessages = new TntMessagesConfig(this);
        tntRegistry = new TntRegistry();
        tntConfig = new TntConfig(this, tntRegistry);
        tntItems = new TntItemUtil(this);
        tntTracker = new TntBlockTracker(this);

        registerListeners(
                new InteractListener(this),
                new PlacementListener(this),
                new BreakListener(this),
                new PrimeListener(this),
                new com.agent1k.core.tnt.listener.ExplosionListener(this)
        );
        var tnt = getCommand("tnt");
        if (tnt == null) throw new IllegalStateException("Команда tnt отсутствует в plugin.yml");
        TntCommand command = new TntCommand(this);
        tnt.setExecutor(command);
        tnt.setTabCompleter(command);
    }

    @Override
    public void onDisable() {
        if (raids != null) raids.shutdown();
        if (telegram != null) telegram.shutdown();
        if (holograms != null) holograms.shutdown();
        if (memberInputs != null) memberInputs.shutdown(false);
        if (regionGUI != null) regionGUI.closeAll(Bukkit.getOnlinePlayers());
        if (regionViews != null) regionViews.shutdown();
        if (api != null) {
            Bukkit.getServicesManager().unregister(FuryRaidsAPI.class, api);
            FuryRaidsProvider.unregister();
        }
        if (database != null) database.shutdown();
        if (regionManager != null && api != null) worldGuardHook.flush();
        if (papiHook != null) papiHook.unregister();
        if (tntPapiHook != null) tntPapiHook.unregister();
        instance = null;
    }

    public void reloadAll() {
        if (memberInputs != null) memberInputs.shutdown(true);
        if (regionViews != null) regionViews.shutdown();
        reloadConfig();
        if (ViewSettings.installDefaults(getConfig(), "view")) saveConfig();
        if (messages != null) messages.reload();
        if (blocks != null) blocks.reload();
        if (databaseConfig != null) {
            databaseConfig.reload();
            if (databaseSettings != null && !databaseSettings.equals(databaseConfig.getSettings())) {
                getLogger().warning("Настройки region/db.yml изменены. Для смены подключения к БД перезапустите сервер.");
            }
        }
        if (tntMessages != null) tntMessages.reload();
        if (tntConfig != null) tntConfig.reload();
        if (menuLoader != null && menuLoader.reload() && regionGUI != null) {
            regionGUI.closeAll(Bukkit.getOnlinePlayers());
        }
        if (regionManager != null) {
            regionManager.invalidateLocationCache();
            regionManager.syncWorldGuard();
        }
        if (holograms != null) holograms.reload();
        if (telegram != null) telegram.reload();
        if (raids != null) raids.reload();
    }

    private void registerListeners(Listener... listeners) {
        for (Listener listener : listeners) Bukkit.getPluginManager().registerEvents(listener, this);
    }

    public Collection<RegionData> loadRegions() {
        return database.loadAll();
    }

    public CompletableFuture<Void> saveRegion(RegionData region) {
        return database.save(region);
    }

    public CompletableFuture<Void> deleteRegion(String id) {
        return database.delete(id);
    }

    public RaidManager getRaids() {
        return raids;
    }

    public Map<String, String> loadRaidDevices() {
        return database.loadRaidDevices();
    }

    public CompletableFuture<Void> saveRaidDevice(String id, String payload) {
        return database.saveRaidDevice(id, payload);
    }

    public CompletableFuture<Void> deleteRaidDevice(String id) {
        return database.deleteRaidDevice(id);
    }

    public Map<UUID, Long> loadTelegramLinks() {
        return database.loadTelegramLinks();
    }

    public CompletableFuture<Void> saveTelegramLink(UUID player, long chat) {
        return database.saveTelegramLink(player, chat);
    }

    public CompletableFuture<Void> deleteTelegramLink(UUID player) {
        return database.deleteTelegramLink(player);
    }

    @Override
    public FileConfiguration getConfig() {
        return getFiles().get("region/config.yml").getConfig();
    }

    @Override
    public void reloadConfig() {
        getFiles().get("region/config.yml").load();
    }

    @Override
    public void saveConfig() {
        getFiles().get("region/config.yml").save();
    }

    @Override
    public void saveDefaultConfig() {
        getFiles().get("region/config.yml").getConfig();
    }

    public FolderLoader getFiles() {
        if (files == null) files = new FolderLoader(this);
        return files;
    }

    @NotNull
    public static FuryRaids instance() {
        return instance;
    }

    @NotNull
    public RegionMessagesConfig getMessages() {
        return messages;
    }

    @NotNull
    public BlockConfig getBlocks() {
        return blocks;
    }

    @NotNull
    public DatabaseConfig getDbConfig() {
        return databaseConfig;
    }

    @NotNull
    public RegionManager getRegionManager() {
        return regionManager;
    }

    @NotNull
    public RegionItemUtil getItems() {
        return items;
    }

    @NotNull
    public WorldGuardHook getWorldGuardHook() {
        return worldGuardHook;
    }

    @NotNull
    public FuryRaidsAPI getAPI() {
        return api;
    }

    @NotNull
    public RegionViewManager getRegionViews() {
        return regionViews;
    }

    @NotNull
    public MenuLoader getMenuLoader() {
        return menuLoader;
    }

    @NotNull
    public RegionGUI getRegionGUI() {
        return regionGUI;
    }

    @NotNull
    public RegionMemberInputManager getMemberInputs() {
        return memberInputs;
    }

    @Nullable
    public HologramManager getHolograms() {
        return holograms;
    }

    @Nullable
    public RegionPAPIHook getPapiHook() {
        return papiHook;
    }

    @NotNull
    public TntMessagesConfig getTntMessages() {
        return tntMessages;
    }

    @NotNull
    public TntConfig getTntConfig() {
        return tntConfig;
    }

    @NotNull
    public TntRegistry getTntRegistry() {
        return tntRegistry;
    }

    @NotNull
    public TntItemUtil getTntItems() {
        return tntItems;
    }

    @NotNull
    public TntBlockTracker getTntTracker() {
        return tntTracker;
    }

    @Nullable
    public CoreManager getCores() {
        return cores;
    }

    @Nullable
    public TelegramManager getTelegram() {
        return telegram;
    }
}
