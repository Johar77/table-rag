package com.tablerag.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import jakarta.annotation.PostConstruct;
import java.nio.file.Files;
import java.nio.file.Path;

@Slf4j
@Configuration
@RequiredArgsConstructor
public class DatabaseConfig {

    private final JdbcTemplate jdbc;
    private final AppProperties props;

    @PostConstruct
    public void initSchema() throws Exception {
        // Ensure data directory exists
        Files.createDirectories(Path.of(props.getDbPath()).getParent());

        // Enable extension loading for sqlite-vec
        enableExtensionLoading();

        // Try to load sqlite-vec extension
        tryLoadSqliteVec();

        // Create base tables
        createBaseTables();
    }

    private void enableExtensionLoading() {
        try {
            // SQLite JDBC requires this pragma to allow load_extension
            jdbc.execute("PRAGMA trusted_schema=ON");
        } catch (Exception e) {
            log.warn("Could not set trusted_schema pragma: {}", e.getMessage());
        }
    }

    private void tryLoadSqliteVec() {
        try {
            jdbc.execute("SELECT load_extension('" + props.getSqliteVecPath() + "')");
            log.info("sqlite-vec extension loaded successfully from: {}", props.getSqliteVecPath());

            // Create vec0 virtual tables
            jdbc.execute("""
                    CREATE VIRTUAL TABLE IF NOT EXISTS schema_vec USING vec0(
                            embedding float[1536],
                            +file_id TEXT,
                            +column_name TEXT,
                            +kind TEXT,
                            +metadata TEXT
                    )
                    """);
            jdbc.execute("""
                    CREATE VIRTUAL TABLE IF NOT EXISTS cell_vec USING vec0(
                            embedding float[1536],
                            +file_id TEXT,
                            +column_name TEXT,
                            +cell_value TEXT,
                            +frequency INTEGER
                    )
                    """);
            log.info("sqlite-vec virtual tables created/verified");
        } catch (Exception e) {
            log.warn("sqlite-vec not available, will use Java cosine similarity fallback. Reason: {}", e.getMessage());
        }
    }

    private void createBaseTables() {
        // Files metadata table
        // current_version: monotonically increasing version; active data table is data_{fileId}_{current_version}
        // content_hash:    SHA-256 prefix of current file bytes, used for NO_CHANGE detection on update
        // status:          ACTIVE (queryable) | UPDATING (new version indexing in background)
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS files (
                        id              INTEGER PRIMARY KEY AUTOINCREMENT,
                        file_id         TEXT NOT NULL UNIQUE,
                        original_name   TEXT NOT NULL,
                        stored_name     TEXT NOT NULL UNIQUE,
                        file_path       TEXT NOT NULL,
                        sheet_name      TEXT NOT NULL,
                        row_count       INTEGER,
                        col_count       INTEGER,
                        status          TEXT DEFAULT 'ACTIVE',
                        current_version INTEGER DEFAULT 1,
                        content_hash    TEXT,
                        create_by       TEXT,
                        update_by       TEXT,
                        create_time     TEXT DEFAULT (datetime('now')),
                        update_time     TEXT DEFAULT (datetime('now')),
                        is_deleted      INTEGER DEFAULT 0
                )
                """);

        // Fallback vector tables (always created, used when sqlite-vec is unavailable)
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS schema_vectors_fallback (
                        id          INTEGER PRIMARY KEY AUTOINCREMENT,
                        file_id     TEXT NOT NULL,
                        column_name TEXT NOT NULL,
                        kind        TEXT NOT NULL,
                        metadata    TEXT NOT NULL,
                        embedding   BLOB NOT NULL,
                        create_by   TEXT,
                        update_by   TEXT,
                        create_time TEXT DEFAULT (datetime('now')),
                        update_time TEXT DEFAULT (datetime('now')),
                        is_deleted  INTEGER DEFAULT 0
                )
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS cell_vectors_fallback (
                        id          INTEGER PRIMARY KEY AUTOINCREMENT,
                        file_id     TEXT NOT NULL,
                        column_name TEXT NOT NULL,
                        cell_value  TEXT NOT NULL,
                        frequency   INTEGER NOT NULL,
                        embedding   BLOB NOT NULL,
                        create_by   TEXT,
                        update_by   TEXT,
                        create_time TEXT DEFAULT (datetime('now')),
                        update_time TEXT DEFAULT (datetime('now')),
                        is_deleted  INTEGER DEFAULT 0
                )
                """);

        // Indexes for faster file_id lookups
        jdbc.execute("CREATE INDEX IF NOT EXISTS idx_schema_fb_file ON schema_vectors_fallback(file_id)");
        jdbc.execute("CREATE INDEX IF NOT EXISTS idx_cell_fb_file ON cell_vectors_fallback(file_id)");

        migrateFilesTable();

        log.debug("SQLite schema initialized");
    }

    /**
     * Idempotent migrations for the files table.
     * SQLite does not support ALTER TABLE ADD COLUMN IF NOT EXISTS,
     * so each migration is wrapped in a try-catch and silently skipped if the column exists.
     */
    private void migrateFilesTable() {
        // status: ACTIVE (normal) | UPDATING (new version indexing in background)
        addColumnIfAbsent("files", "status", "TEXT DEFAULT 'ACTIVE'");
        // current_version: which data_{fileId}_{N} table is currently active
        addColumnIfAbsent("files", "current_version", "INTEGER DEFAULT 1");
        // content_hash: SHA-256[0:16] of current file bytes, for NO_CHANGE detection
        addColumnIfAbsent("files", "content_hash", "TEXT");

        // Ensure all existing active records have a non-null status and version
        jdbc.update("UPDATE files SET status='ACTIVE' WHERE status IS NULL AND is_deleted=0");
        jdbc.update("UPDATE files SET current_version=1 WHERE current_version IS NULL");
        // Back-fill content_hash from file_id for records created before this migration
        jdbc.update("UPDATE files SET content_hash=file_id WHERE content_hash IS NULL");
    }

    private void addColumnIfAbsent(String table, String column, String definition) {
        try {
            jdbc.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
            log.info("Schema migration: added column {}.{}", table, column);
        } catch (Exception e) {
            // SQLite throws "duplicate column name" if column already exists — safe to ignore
            log.debug("Schema migration: column {}.{} already exists, skipping", table, column);
        }
    }
}
