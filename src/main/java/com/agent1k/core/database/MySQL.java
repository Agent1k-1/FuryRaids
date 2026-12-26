package com.agent1k.core.database;

import com.agent1k.core.config.DatabaseConfig;
import com.agent1k.FuryRaids;
import com.mysql.cj.jdbc.Driver;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashSet;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;

public final class MySQL extends AbstractDatabase {

    public MySQL(FuryRaids plugin, DatabaseConfig.Settings settings) {
        super(plugin, settings);
    }

    @Override
    protected Connection openConnection() throws SQLException {
        Properties properties = new Properties();
        properties.setProperty("user", settings.username());
        properties.setProperty("password", settings.password());
        properties.setProperty("sslMode", settings.useSsl() ? "REQUIRED" : "DISABLED");
        properties.setProperty("allowPublicKeyRetrieval", String.valueOf(!settings.useSsl()));
        properties.setProperty("connectTimeout", "10000");
        properties.setProperty("socketTimeout", "15000");
        properties.setProperty("tcpKeepAlive", "true");
        properties.setProperty("characterEncoding", "UTF-8");
        properties.setProperty("connectionTimeZone", "UTC");
        String database = URLEncoder.encode(settings.database(), StandardCharsets.UTF_8).replace("+", "%20");
        return new Driver().connect("jdbc:mysql://" + settings.host() + ":" + settings.port() + "/" + database, properties);
    }

    @Override
    protected void createSchema(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS regions (
                        id VARCHAR(36) NOT NULL PRIMARY KEY,
                        owner VARCHAR(36) NOT NULL,
                        world VARCHAR(255) NOT NULL,
                        x INTEGER NOT NULL,
                        y INTEGER NOT NULL,
                        z INTEGER NOT NULL,
                        radius INTEGER NOT NULL,
                        type_id INTEGER NOT NULL,
                        flags TEXT NOT NULL,
                        members MEDIUMTEXT NOT NULL,
                        durability INTEGER,
                        max_durability INTEGER,
                        last_damage_time BIGINT NOT NULL DEFAULT 0
                    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                    """);
        }
        Set<String> columns = new HashSet<>();
        try (ResultSet info = connection.getMetaData().getColumns(connection.getCatalog(), null, "regions", null)) {
            while (info.next()) columns.add(info.getString("COLUMN_NAME").toLowerCase(Locale.ROOT));
        }
        migrateColumns(connection, columns);
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS raid_devices (id VARCHAR(36) NOT NULL PRIMARY KEY, payload TEXT NOT NULL)");
        }
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS telegram_links (
                        player_uuid VARCHAR(36) NOT NULL PRIMARY KEY,
                        chat_id BIGINT NOT NULL UNIQUE
                    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                    """);
        }
    }

    @Override
    protected String upsertSql() {
        return """
                INSERT INTO regions(id, owner, world, x, y, z, radius, type_id, flags, members, durability, max_durability, last_damage_time, raid_state)
                VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                ON DUPLICATE KEY UPDATE
                    owner=VALUES(owner),
                    world=VALUES(world),
                    x=VALUES(x), y=VALUES(y), z=VALUES(z),
                    radius=VALUES(radius),
                    type_id=VALUES(type_id),
                    flags=VALUES(flags),
                    members=VALUES(members),
                    durability=VALUES(durability),
                    max_durability=VALUES(max_durability),
                    last_damage_time=VALUES(last_damage_time),
                    raid_state=VALUES(raid_state)
                """;
    }

    @Override
    protected String deviceUpsertSql() {
        return "INSERT INTO raid_devices(id,payload) VALUES(?,?) ON DUPLICATE KEY UPDATE payload=VALUES(payload)";
    }
}
