package com.agent1k.core.database;

import com.agent1k.core.config.DatabaseConfig;
import com.agent1k.FuryRaids;
import org.sqlite.JDBC;

import java.io.IOException;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashSet;
import java.util.Properties;
import java.util.Set;

public final class SQLite extends AbstractDatabase {

    public SQLite(FuryRaids plugin, DatabaseConfig.Settings settings) {
        super(plugin, settings);
    }

    @Override
    protected Connection openConnection() throws SQLException {
        try {
            Files.createDirectories(settings.sqliteFile().getParent());
        } catch (IOException e) {
            throw new SQLException("Не удалось подготовить SQLite регионов", e);
        }
        Connection connection = new JDBC().connect("jdbc:sqlite:" + settings.sqliteFile(), new Properties());
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA busy_timeout = 10000");
        } catch (SQLException e) {
            connection.close();
            throw e;
        }
        return connection;
    }

    @Override
    protected void createSchema(Connection connection) throws SQLException {
        Set<String> columns = new HashSet<>();
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS regions (
                        id TEXT PRIMARY KEY,
                        owner TEXT NOT NULL,
                        world TEXT NOT NULL,
                        x INTEGER NOT NULL,
                        y INTEGER NOT NULL,
                        z INTEGER NOT NULL,
                        radius INTEGER NOT NULL,
                        type_id INTEGER NOT NULL,
                        flags TEXT NOT NULL,
                        members TEXT NOT NULL,
                        durability INTEGER,
                        max_durability INTEGER,
                        last_damage_time INTEGER NOT NULL DEFAULT 0
                    )
                    """);
            try (ResultSet info = statement.executeQuery("PRAGMA table_info(regions)")) {
                while (info.next()) columns.add(info.getString("name"));
            }
        }
        migrateColumns(connection, columns);
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS raid_devices (id VARCHAR(36) NOT NULL PRIMARY KEY, payload TEXT NOT NULL)");
        }
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS telegram_links (
                        player_uuid TEXT NOT NULL PRIMARY KEY,
                        chat_id INTEGER NOT NULL UNIQUE
                    )
                    """);
        }
    }

    @Override
    protected String upsertSql() {
        return """
                INSERT INTO regions(id, owner, world, x, y, z, radius, type_id, flags, members, durability, max_durability, last_damage_time, raid_state)
                VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                ON CONFLICT(id) DO UPDATE SET
                    owner=excluded.owner,
                    world=excluded.world,
                    x=excluded.x, y=excluded.y, z=excluded.z,
                    radius=excluded.radius,
                    type_id=excluded.type_id,
                    flags=excluded.flags,
                    members=excluded.members,
                    durability=excluded.durability,
                    max_durability=excluded.max_durability,
                    last_damage_time=excluded.last_damage_time,
                    raid_state=excluded.raid_state
                """;
    }

    @Override
    protected String deviceUpsertSql() {
        return "INSERT INTO raid_devices(id,payload) VALUES(?,?) ON CONFLICT(id) DO UPDATE SET payload=excluded.payload";
    }
}
