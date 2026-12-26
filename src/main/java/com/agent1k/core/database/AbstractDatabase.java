package com.agent1k.core.database;

import com.agent1k.core.raid.RaidState;
import com.agent1k.core.config.DatabaseConfig;
import com.agent1k.FuryRaids;
import com.agent1k.api.flag.RegionFlag;
import org.jetbrains.annotations.NotNull;
import com.agent1k.core.region.data.RegionData;
import com.agent1k.core.region.data.RegionType;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

public abstract class AbstractDatabase {

    private final FuryRaids plugin;
    protected final DatabaseConfig.Settings settings;
    private final Logger logger;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "FuryRaids-DB");
        t.setDaemon(true);
        return t;
    });
    private Connection connection;
    private boolean initialized;

    protected AbstractDatabase(FuryRaids plugin, DatabaseConfig.Settings settings) {
        this.plugin = plugin;
        this.settings = settings;
        this.logger = plugin.getLogger();
    }

    protected abstract Connection openConnection() throws SQLException;
    protected abstract void createSchema(Connection connection) throws SQLException;
    protected abstract String upsertSql();
    protected abstract String deviceUpsertSql();

    protected final void migrateColumns(Connection connection, Set<String> columns) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            if (!columns.contains("raid_state")) statement.executeUpdate("ALTER TABLE regions ADD COLUMN raid_state TEXT");
            if (!columns.contains("durability")) statement.executeUpdate("ALTER TABLE regions ADD COLUMN durability INTEGER");
            if (!columns.contains("max_durability")) statement.executeUpdate("ALTER TABLE regions ADD COLUMN max_durability INTEGER");
            if (!columns.contains("last_damage_time")) statement.executeUpdate("ALTER TABLE regions ADD COLUMN last_damage_time BIGINT NOT NULL DEFAULT 0");
        }
    }

    public void init() {
        CompletableFuture.runAsync(() -> {
            try {
                connection = openConnection();
                createSchema(connection);
                initialized = true;
            } catch (SQLException e) {
                throw new IllegalStateException("Ошибка инициализации БД регионов", e);
            }
        }, executor).join();
    }

    private Connection connection() throws SQLException {
        if (!initialized) throw new IllegalStateException("БД не подключена");
        if (connection == null || connection.isClosed() || !connection.isValid(5)) {
            if (connection != null && !connection.isClosed()) connection.close();
            connection = openConnection();
        }
        return connection;
    }

    @NotNull
    public Collection<RegionData> loadAll() {
        return CompletableFuture.supplyAsync(this::loadAllSync, executor).join();
    }

    private Collection<RegionData> loadAllSync() {
        Collection<RegionData> out = new ArrayList<>();
        Collection<RegionData> migrated = new ArrayList<>();
        try (Statement s = connection().createStatement();
             ResultSet rs = s.executeQuery("SELECT * FROM regions")) {
            while (rs.next()) {
                RegionData region = fromRow(rs);
                out.add(region);
                if (rs.getObject("max_durability") == null || rs.getObject("durability") == null) migrated.add(region);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Ошибка загрузки регионов", e);
        }
        for (RegionData region : migrated) saveSync(region);
        return out;
    }

    @NotNull
    public CompletableFuture<Void> save(@NotNull RegionData region) {
        RegionData snapshot = new RegionData(region.getId(), region.getOwner(), region.getWorld(),
                region.getX(), region.getY(), region.getZ(), region.getRadius(), region.getTypeId(),
                region.membersSnapshot(), region.getFlags(), region.getDurability(),
                region.getMaxDurability(), region.getLastDamageTime());
        snapshot.setRaid(region.getRaid().copy());
        return CompletableFuture.runAsync(() -> saveSync(snapshot), executor);
    }

    @NotNull
    public CompletableFuture<Void> delete(@NotNull String id) {
        return CompletableFuture.runAsync(() -> deleteSync(id), executor);
    }

    private void saveSync(@NotNull RegionData r) {
        try (PreparedStatement ps = connection().prepareStatement(upsertSql())) {
            ps.setString(1, r.getId());
            ps.setString(2, r.getOwner().toString());
            ps.setString(3, r.getWorld());
            ps.setInt(4, r.getX());
            ps.setInt(5, r.getY());
            ps.setInt(6, r.getZ());
            ps.setInt(7, r.getRadius());
            ps.setInt(8, r.getTypeId());
            ps.setString(9, encodeFlags(r.getFlags()));
            ps.setString(10, encodeMembers(r.membersSnapshot()));
            ps.setInt(11, r.getDurability());
            ps.setInt(12, r.getMaxDurability());
            ps.setLong(13, r.getLastDamageTime());
            ps.setString(14, r.getRaid().encode());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Ошибка сохранения региона " + r.getId(), e);
        }
    }

    private void deleteSync(@NotNull String id) {
        try (PreparedStatement ps = connection().prepareStatement("DELETE FROM regions WHERE id=?")) {
            ps.setString(1, id);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Ошибка удаления региона " + id, e);
        }
    }

    @NotNull
    private RegionData fromRow(@NotNull ResultSet rs) throws SQLException {
        RegionType type = plugin.getBlocks().byId(rs.getInt("type_id"));
        int maximum = rs.getObject("max_durability") == null
                ? (type == null ? 5 : type.durability()) : Math.max(0, rs.getInt("max_durability"));
        int current = rs.getObject("durability") == null ? maximum : rs.getInt("durability");
        RegionData region = new RegionData(
                rs.getString("id"),
                UUID.fromString(rs.getString("owner")),
                rs.getString("world"),
                rs.getInt("x"), rs.getInt("y"), rs.getInt("z"),
                rs.getInt("radius"),
                rs.getInt("type_id"),
                decodeMembers(rs.getString("members")),
                decodeFlags(rs.getString("flags")), current, maximum, rs.getLong("last_damage_time")
        );
        region.setRaid(RaidState.decode(rs.getString("raid_state")));
        return region;
    }

    @NotNull
    private String encodeFlags(@NotNull EnumMap<RegionFlag, Boolean> flags) {
        StringBuilder sb = new StringBuilder();
        boolean first = true;
        for (var e : flags.entrySet()) {
            if (!first) sb.append(';');
            sb.append(e.getKey().getKey()).append('=').append(e.getValue());
            first = false;
        }
        return sb.toString();
    }

    @NotNull
    private EnumMap<RegionFlag, Boolean> decodeFlags(@NotNull String raw) {
        EnumMap<RegionFlag, Boolean> map = RegionFlag.defaults();
        if (raw.isEmpty()) return map;
        for (String part : raw.split(";")) {
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            RegionFlag flag = RegionFlag.from(part.substring(0, eq));
            if (flag == null) continue;
            map.put(flag, Boolean.parseBoolean(part.substring(eq + 1)));
        }
        return map;
    }

    @NotNull
    private String encodeMembers(@NotNull Set<UUID> members) {
        StringBuilder sb = new StringBuilder();
        boolean first = true;
        for (UUID u : members) {
            if (!first) sb.append(',');
            sb.append(u);
            first = false;
        }
        return sb.toString();
    }

    @NotNull
    private Set<UUID> decodeMembers(@NotNull String raw) {
        Set<UUID> set = new HashSet<>();
        if (raw.isEmpty()) return set;
        for (String part : raw.split(",")) {
            if (part.isBlank()) continue;
            try {
                set.add(UUID.fromString(part));
            } catch (IllegalArgumentException ignored) {}
        }
        return set;
    }

    public Map<UUID, Long> loadTelegramLinks() {
        return CompletableFuture.supplyAsync(() -> {
            Map<UUID, Long> links = new HashMap<>();
            try (Statement statement = connection().createStatement();
                 ResultSet rows = statement.executeQuery("SELECT player_uuid, chat_id FROM telegram_links")) {
                while (rows.next()) links.put(UUID.fromString(rows.getString("player_uuid")), rows.getLong("chat_id"));
            } catch (SQLException e) {
                throw new IllegalStateException("Ошибка загрузки привязок Telegram", e);
            }
            return links;
        }, executor).join();
    }

    public CompletableFuture<Void> saveTelegramLink(UUID player, long chat) {
        return CompletableFuture.runAsync(() -> {
            try (PreparedStatement statement = connection().prepareStatement("INSERT INTO telegram_links(player_uuid, chat_id) VALUES(?,?)")) {
                statement.setString(1, player.toString());
                statement.setLong(2, chat);
                statement.executeUpdate();
            } catch (SQLException e) {
                throw new IllegalStateException("Ошибка сохранения привязки Telegram", e);
            }
        }, executor);
    }

    public CompletableFuture<Void> deleteTelegramLink(UUID player) {
        return CompletableFuture.runAsync(() -> {
            try (PreparedStatement statement = connection().prepareStatement("DELETE FROM telegram_links WHERE player_uuid=?")) {
                statement.setString(1, player.toString());
                statement.executeUpdate();
            } catch (SQLException e) {
                throw new IllegalStateException("Ошибка удаления привязки Telegram", e);
            }
        }, executor);
    }

    public Map<String, String> loadRaidDevices() {
        return CompletableFuture.supplyAsync(() -> {
            Map<String, String> result = new HashMap<>();
            try (Statement s = connection().createStatement(); ResultSet rows = s.executeQuery("SELECT id, payload FROM raid_devices")) {
                while (rows.next()) result.put(rows.getString(1), rows.getString(2));
            } catch (SQLException e) { throw new IllegalStateException("Ошибка загрузки осадных маяков", e); }
            return result;
        }, executor).join();
    }

    public CompletableFuture<Void> saveRaidDevice(String id, String payload) {
        return CompletableFuture.runAsync(() -> {
            try (PreparedStatement s = connection().prepareStatement(deviceUpsertSql())) {
                s.setString(1, id);
                s.setString(2, payload);
                s.executeUpdate();
            } catch (SQLException e) { throw new IllegalStateException("Ошибка сохранения осадного маяка", e); }
        }, executor);
    }

    public CompletableFuture<Void> deleteRaidDevice(String id) {
        return CompletableFuture.runAsync(() -> {
            try (PreparedStatement s = connection().prepareStatement("DELETE FROM raid_devices WHERE id=?")) {
                s.setString(1, id);
                s.executeUpdate();
            } catch (SQLException e) { throw new IllegalStateException("Ошибка удаления осадного маяка", e); }
        }, executor);
    }

    public void shutdown() {
        if (executor.isShutdown()) return;
        CompletableFuture.runAsync(() -> {
            try {
                if (connection != null) connection.close();
            } catch (SQLException e) {
                logger.severe("Ошибка закрытия БД регионов: " + e.getMessage());
            } finally {
                connection = null;
                initialized = false;
            }
        }, executor);
        executor.shutdown();
        try {
            if (!executor.awaitTermination(30, TimeUnit.SECONDS)) {
                logger.severe("Очередь БД не завершена: соединение закроется после завершения задач.");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
