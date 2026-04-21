package com.tablerag.ingestion;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Component
@RequiredArgsConstructor
public class SqliteLoader {

    private final JdbcTemplate jdbc;

    /**
     * Creates a SQLite table with the given name and bulk-inserts all rows.
     * All column values are stored as TEXT to avoid type-coercion issues.
     * Column names are double-quoted to handle reserved words and spaces.
     *
     * <p>Callers are responsible for building the table name. The hot-update pipeline uses
     * versioned names ({@code data_{fileId}_{version}}) so the active table is never touched
     * while re-indexing is in progress.
     *
     * @param tableName target SQLite table name (caller-supplied, e.g. "data_ab12_1")
     * @param columns   ordered list of column names
     * @param rows      data rows as column name -> string value maps
     */
    public void load(String tableName, List<String> columns, List<Map<String, String>> rows) {
        log.debug("Loading {} rows into table {}", rows.size(), tableName);

        // Drop existing table if re-indexing the same slot
        jdbc.execute("DROP TABLE IF EXISTS \"" + tableName + "\"");

        // Build CREATE TABLE DDL
        String colDefs = columns.stream()
                .map(col -> "\"" + escapeQuotes(col) + "\" TEXT")
                .collect(Collectors.joining(", "));
        jdbc.execute("CREATE TABLE \"" + tableName + "\" (" + colDefs + ")");

        if (rows.isEmpty()) {
            log.debug("No data rows to insert for {}", tableName);
            return;
        }

        // Build INSERT statement
        String colList = columns.stream()
                .map(col -> "\"" + escapeQuotes(col) + "\"")
                .collect(Collectors.joining(", "));
        String placeholders = columns.stream()
                .map(c -> "?")
                .collect(Collectors.joining(", "));
        String insertSql = "INSERT INTO \"" + tableName + "\" (" + colList + ") VALUES (" + placeholders + ")";

        // Batch insert in chunks of 500
        int batchSize = 500;
        for (int start = 0; start < rows.size(); start += batchSize) {
            List<Map<String, String>> batch = rows.subList(start, Math.min(start + batchSize, rows.size()));
            List<Object[]> batchArgs = batch.stream()
                    .map(row -> columns.stream().map(row::get).toArray())
                    .toList();
            jdbc.batchUpdate(insertSql, batchArgs);
        }

        log.debug("Inserted {} rows into {}", rows.size(), tableName);
    }

    /**
     * Checks whether a data table with the given name already exists.
     */
    public boolean exists(String tableName) {
        Integer count = jdbc.queryForObject(
                "SELECT count(*) FROM sqlite_master WHERE type='table' AND name=?",
                Integer.class, tableName);
        return count != null && count > 0;
    }

    private String escapeQuotes(String name) {
        return name.replace("\"", "\"\"");
    }
}
