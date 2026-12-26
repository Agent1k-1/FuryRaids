package com.agent1k.core.config;

import com.agent1k.core.database.DatabaseType;
import com.agent1k.FuryRaids;
import com.agent1k.core.file.AbstractFileConfig;

import java.nio.file.Path;

public final class DatabaseConfig extends AbstractFileConfig {
    private Settings settings;

    public DatabaseConfig(FuryRaids plugin) {
        super(plugin, "region/db.yml");
        load();
    }

    @Override
    protected void onLoad() {
        DatabaseType type = DatabaseType.from(config.getString("database-type.type", "sqlite"));
        String name = config.getString("sqlite.file", "region.sqlite").trim();
        Path directory = plugin.getDataFolder().toPath().toAbsolutePath().resolve("region").normalize();
        Path relative = Path.of(name);
        Path sqliteFile = directory.resolve(relative).normalize();
        if (name.isEmpty() || relative.isAbsolute() || !sqliteFile.startsWith(directory) || sqliteFile.equals(directory)) {
            throw new IllegalArgumentException("sqlite.file должен указывать файл внутри папки region");
        }
        String host = config.getString("mysql.host", "localhost").trim();
        int port = config.getInt("mysql.port", 3306);
        String database = config.getString("mysql.database", "").trim();
        String username = config.getString("mysql.username", "").trim();
        String password = config.getString("mysql.password", "");
        boolean useSsl = config.getBoolean("mysql.use-ssl", false);
        if (type == DatabaseType.MYSQL && (host.isEmpty() || database.isEmpty() || username.isEmpty() || port < 1 || port > 65535)) {
            throw new IllegalArgumentException("Укажите mysql.host, mysql.database, mysql.username и порт от 1 до 65535 в region/db.yml");
        }
        settings = new Settings(type, sqliteFile, host, port, database, username, password, useSsl);
    }

    public DatabaseType getType() {
        return settings.type();
    }

    public Settings getSettings() {
        return settings;
    }

    public record Settings(DatabaseType type, Path sqliteFile, String host, int port, String database,
                           String username, String password, boolean useSsl) {
        @Override
        public String toString() {
            return "DatabaseSettings[type=" + type + "]";
        }
    }
}
