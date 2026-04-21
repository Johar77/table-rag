package com.tablerag.retrieval;

import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * VectorStore implementation using the sqlite-vec extension.
 * Uses vec0 virtual tables (schema_vec, cell_vec) for KNN search.
 * Also writes to the fallback tables for seamless degradation.
 *
 * <p>sqlite-vec v0.1.x KNN query syntax:
 * <pre>
 *   SELECT col, distance FROM table
 *   WHERE embedding MATCH ? AND k = ? AND aux_col = ?
 * </pre>
 *
 * <p>Connection-refresh resilience: HikariCP recreates connections after maxLifetime (default 30 min).
 * New connections lose the loaded extension. {@code ensureExtension()} reloads it before each
 * search/insert — reloading an already-loaded extension is a no-op in SQLite.
 */
@Slf4j
public class SqliteVecStore implements VectorStore {

    private final JdbcTemplate jdbc;
    private final EmbeddingModel embeddingModel;
    /** Path passed to load_extension(); no file suffix — SQLite appends .dll/.so/.dylib. */
    private final String sqliteVecPath;

    public SqliteVecStore(JdbcTemplate jdbc, EmbeddingModel embeddingModel, String sqliteVecPath) {
        this.jdbc = jdbc;
        this.embeddingModel = embeddingModel;
        this.sqliteVecPath = sqliteVecPath;
    }

    // ─── Insert ───────────────────────────────────────────────────────────────

    @Override
    public void insertSchema(String fileId, List<SchemaRecord> records) {
        ensureExtension();
        // Delete existing entries for this fileId (vec0 doesn't support UPDATE)
        jdbc.update("DELETE FROM schema_vec WHERE file_id=?", fileId);

        String sql = "INSERT INTO schema_vec (embedding, file_id, column_name, kind, metadata) VALUES (?, ?, ?, ?, ?)";
        for (SchemaRecord r : records) {
            jdbc.update(sql, toVecF32(r.getEmbedding()), r.getFileId(),
                    r.getColumnName(), r.getKind(), r.getMetadata());
        }

        // Also write to fallback table
        writeFallbackSchema(fileId, records);
        log.debug("Inserted {} schema records (sqlite-vec) for fileId={}", records.size(), fileId);
    }

    @Override
    public void insertCells(String fileId, List<CellRecord> records) {
        ensureExtension();
        jdbc.update("DELETE FROM cell_vec WHERE file_id=?", fileId);

        String sql = "INSERT INTO cell_vec"
                + " (embedding, file_id, column_name, cell_value, frequency)"
                + " VALUES (?, ?, ?, ?, ?)";
        for (CellRecord r : records) {
            jdbc.update(sql, toVecF32(r.getEmbedding()), r.getFileId(),
                    r.getColumnName(), r.getCellValue(), r.getFrequency());
        }

        writeFallbackCells(fileId, records);
        log.debug("Inserted {} cell records (sqlite-vec) for fileId={}", records.size(), fileId);
    }

    // ─── Search ───────────────────────────────────────────────────────────────

    @Override
    public List<SearchHit> searchSchema(String fileId, List<float[]> queryEmbeddings, int topK) {
        ensureExtension();
        Map<String, SearchHit> best = new LinkedHashMap<>();

        for (float[] qEmb : queryEmbeddings) {
            byte[] vecParam = toVecF32(qEmb);
            List<SearchHit> hits = jdbc.query("""
                    SELECT file_id, column_name, kind, metadata, distance
                    FROM schema_vec
                    WHERE embedding MATCH ?
                        AND k = ?
                    ORDER BY distance
                    """,
                    (rs, i) -> {
                        SearchHit h = new SearchHit();
                        h.setSource("schema");
                        h.setFileId(rs.getString("file_id"));
                        h.setColumnName(rs.getString("column_name"));
                        h.setKind(rs.getString("kind"));
                        h.setMetadata(rs.getString("metadata"));
                        h.setDistance(rs.getDouble("distance"));
                        return h;
                    }, vecParam, topK * 10);

            // post-filter by fileId
            hits = hits.stream().filter(h -> fileId.equals(h.getFileId())).toList();

            for (SearchHit h : hits) {
                String key = h.getColumnName();
                if (!best.containsKey(key) || h.getDistance() < best.get(key).getDistance()) {
                    best.put(key, h);
                }
            }
        }

        return best.values().stream()
                .sorted(Comparator.comparingDouble(SearchHit::getDistance))
                .limit(topK)
                .toList();
    }

    @Override
    public List<SearchHit> searchCells(String fileId, List<float[]> queryEmbeddings, int topK) {
        ensureExtension();
        Map<String, SearchHit> best = new LinkedHashMap<>();

        for (float[] qEmb : queryEmbeddings) {
            byte[] vecParam = toVecF32(qEmb);
            List<SearchHit> hits = jdbc.query("""
                    SELECT file_id, column_name, cell_value, frequency, distance
                    FROM cell_vec
                    WHERE embedding MATCH ?
                        AND k = ?
                    ORDER BY distance
                    """,
                    (rs, i) -> {
                        SearchHit h = new SearchHit();
                        h.setSource("cell");
                        h.setFileId(rs.getString("file_id"));
                        h.setColumnName(rs.getString("column_name"));
                        h.setCellValue(rs.getString("cell_value"));
                        h.setFrequency(rs.getInt("frequency"));
                        h.setDistance(rs.getDouble("distance"));
                        return h;
                    }, vecParam, topK * 10);

            // post-filter by fileId
            hits = hits.stream().filter(h -> fileId.equals(h.getFileId())).toList();

            for (SearchHit h : hits) {
                String key = h.getColumnName() + "::" + h.getCellValue();
                if (!best.containsKey(key) || h.getDistance() < best.get(key).getDistance()) {
                    best.put(key, h);
                }
            }
        }

        return best.values().stream()
                .sorted(Comparator.comparingDouble(SearchHit::getDistance))
                .limit(topK)
                .toList();
    }

    // ─── Helpers ──────────────────────────────────────────────────────────────

    /**
     * Reloads the sqlite-vec extension on the current JDBC connection.
     * Called before every search/insert to survive HikariCP connection refresh (maxLifetime).
     * Reloading an already-loaded extension is a no-op in SQLite.
     */
    private void ensureExtension() {
        try {
            jdbc.execute("SELECT load_extension('" + sqliteVecPath.replace("'", "''") + "')");
        } catch (Exception e) {
            // Expected on first load after startup (extension not yet loaded on this connection).
            // If the extension is genuinely missing the subsequent query will fail with a clear error.
            log.debug("sqlite-vec ensureExtension: {}", e.getMessage());
        }
    }

    /**
     * Converts float[] to sqlite-vec's vec_f32 binary format.
     * Format: 4-byte little-endian floats (same as raw IEEE 754).
     */
    private byte[] toVecF32(float[] embedding) {
        ByteBuffer buf = ByteBuffer.allocate(embedding.length * 4)
                .order(ByteOrder.LITTLE_ENDIAN);
        for (float f : embedding) {
            buf.putFloat(f);
        }
        return buf.array();
    }

    private void writeFallbackSchema(String fileId, List<SchemaRecord> records) {
        jdbc.update("DELETE FROM schema_vectors_fallback WHERE file_id=?", fileId);
        String sql = """
                INSERT INTO schema_vectors_fallback
                    (file_id, column_name, kind, metadata, embedding,
                     create_time, update_time, is_deleted)
                VALUES (?, ?, ?, ?, ?, datetime('now'), datetime('now'), 0)
                """;
        List<Object[]> batch = records.stream()
                .map(r -> new Object[]{r.getFileId(), r.getColumnName(), r.getKind(),
                        r.getMetadata(), toVecF32(r.getEmbedding())})
                .toList();
        jdbc.batchUpdate(sql, batch);
    }

    private void writeFallbackCells(String fileId, List<CellRecord> records) {
        jdbc.update("DELETE FROM cell_vectors_fallback WHERE file_id=?", fileId);
        String sql = """
                INSERT INTO cell_vectors_fallback
                    (file_id, column_name, cell_value, frequency, embedding,
                     create_time, update_time, is_deleted)
                VALUES (?, ?, ?, ?, ?, datetime('now'), datetime('now'), 0)
                """;
        List<Object[]> batch = records.stream()
                .map(r -> new Object[]{r.getFileId(), r.getColumnName(), r.getCellValue(),
                        r.getFrequency(), toVecF32(r.getEmbedding())})
                .toList();
        jdbc.batchUpdate(sql, batch);
    }
}
