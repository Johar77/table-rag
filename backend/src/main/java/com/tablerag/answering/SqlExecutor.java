package com.tablerag.answering;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class SqlExecutor {

    private static final int MAX_ROWS = 50;
    private static final int QUERY_TIMEOUT_SECONDS = 10;

    private final JdbcTemplate jdbc;

    public record ExecutionResult(String output, boolean success) { }

    /**
      * Executes a SELECT-only SQL statement against SQLite.
      * Returns a Markdown table string on success, or an error message on failure.
      *
      * @param sql       LLM-generated SQL (expected to be a SELECT statement)
      * @param tableName hint for logging; table name is embedded in the SQL itself
      */
    public ExecutionResult execute(String sql) {
        String cleaned = cleanSql(sql);

        // Safety check: only allow SELECT
        if (!cleaned.trim().toUpperCase().startsWith("SELECT")) {
            String preview = cleaned.substring(0, Math.min(50, cleaned.length()));
            return new ExecutionResult(
                    "ERROR: Only SELECT statements are allowed. Got: " + preview,
                    false);
        }

        try {
            return jdbc.execute((Connection conn) -> {
                try (Statement stmt = conn.createStatement()) {
                    stmt.setQueryTimeout(QUERY_TIMEOUT_SECONDS);
                    boolean hasResultSet = stmt.execute(cleaned);

                    if (!hasResultSet) {
                        return new ExecutionResult("Query executed but returned no result set.", false);
                    }

                    try (ResultSet rs = stmt.getResultSet()) {
                        return new ExecutionResult(toMarkdownTable(rs), true);
                    }
                }
            });
        } catch (Exception e) {
            log.debug("SQL execution error: {}", e.getMessage());
            return new ExecutionResult("ERROR: " + e.getMessage(), false);
        }
    }

    private String toMarkdownTable(ResultSet rs) throws SQLException {
        ResultSetMetaData meta = rs.getMetaData();
        int cols = meta.getColumnCount();

        List<String> headers = new ArrayList<>();
        for (int i = 1; i <= cols; i++) {
            headers.add(meta.getColumnName(i));
        }

        List<List<String>> dataRows = new ArrayList<>();
        int rowCount = 0;
        while (rs.next() && rowCount < MAX_ROWS) {
            List<String> row = new ArrayList<>();
            for (int i = 1; i <= cols; i++) {
                Object val = rs.getObject(i);
                row.add(val == null ? "NULL" : val.toString());
            }
            dataRows.add(row);
            rowCount++;
        }

        if (dataRows.isEmpty()) {
            return "(empty result set)";
        }

        StringBuilder sb = new StringBuilder();
        // Header row
        sb.append("| ").append(String.join(" | ", headers)).append(" |\n");
        // Separator
        sb.append("| ").append(String.join(" | ", headers.stream().map(h -> "---").toList())).append(" |\n");
        // Data rows
        for (List<String> row : dataRows) {
            sb.append("| ").append(String.join(" | ", row)).append(" |\n");
        }

        if (rowCount == MAX_ROWS) {
            boolean hasMore;
            try {
                hasMore = rs.next();
            } catch (Exception e) {
                hasMore = false;
            }
            if (hasMore) {
                sb.append("\n_(showing first ").append(MAX_ROWS).append(" rows)_");
            }
        }

        return sb.toString();
    }

    /** Strips markdown code fences from LLM output */
    private String cleanSql(String sql) {
        if (sql == null) {
            return "";
        }
        sql = sql.strip();
        // Remove ```sql ... ``` or ``` ... ```
        if (sql.startsWith("```")) {
            sql = sql.replaceFirst("^```(?:sql)?\\s*", "");
            sql = sql.replaceFirst("\\s*```$", "");
        }
        return sql.strip();
    }
}
