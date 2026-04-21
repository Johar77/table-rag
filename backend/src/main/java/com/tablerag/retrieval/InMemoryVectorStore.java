package com.tablerag.retrieval;

import lombok.RequiredArgsConstructor;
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
  * Fallback VectorStore implementation using Java cosine similarity.
  * Embeddings are stored as BLOB in SQLite (schema_vectors_fallback / cell_vectors_fallback).
  * At search time, embeddings for the target fileId are loaded into memory and
  * cosine similarity is computed in Java.
  *
  * Performance: 10,000 vectors × 1536 dims ≈ 60MB RAM, ~10ms per search. Sufficient for MVP.
  */
@Slf4j
@RequiredArgsConstructor
public class InMemoryVectorStore implements VectorStore {

    private final JdbcTemplate jdbc;
    private final EmbeddingModel embeddingModel;

    // ─── Insert ───────────────────────────────────────────────────────────────

    @Override
    public void insertSchema(String fileId, List<SchemaRecord> records) {
        // Delete existing records for this fileId (re-index scenario)
        jdbc.update("DELETE FROM schema_vectors_fallback WHERE file_id=?", fileId);

        String sql = """
                INSERT INTO schema_vectors_fallback
                    (file_id, column_name, kind, metadata, embedding,
                     create_time, update_time, is_deleted)
                VALUES (?, ?, ?, ?, ?, datetime('now'), datetime('now'), 0)
                """;
        List<Object[]> batch = records.stream()
                .map(r -> new Object[]{r.getFileId(), r.getColumnName(), r.getKind(),
                        r.getMetadata(), toBlob(r.getEmbedding())})
                .toList();
        jdbc.batchUpdate(sql, batch);
        log.debug("Inserted {} schema records (fallback) for fileId={}", records.size(), fileId);
    }

    @Override
    public void insertCells(String fileId, List<CellRecord> records) {
        jdbc.update("DELETE FROM cell_vectors_fallback WHERE file_id=?", fileId);

        String sql = """
                INSERT INTO cell_vectors_fallback
                    (file_id, column_name, cell_value, frequency, embedding,
                     create_time, update_time, is_deleted)
                VALUES (?, ?, ?, ?, ?, datetime('now'), datetime('now'), 0)
                """;
        List<Object[]> batch = records.stream()
                .map(r -> new Object[]{r.getFileId(), r.getColumnName(), r.getCellValue(),
                        r.getFrequency(), toBlob(r.getEmbedding())})
                .toList();
        jdbc.batchUpdate(sql, batch);
        log.debug("Inserted {} cell records (fallback) for fileId={}", records.size(), fileId);
    }

    // ─── Search ───────────────────────────────────────────────────────────────

    @Override
    public List<SearchHit> searchSchema(String fileId, List<float[]> queryEmbeddings, int topK) {
        List<Object[]> rows = jdbc.query("""
                SELECT column_name, kind, metadata, embedding FROM schema_vectors_fallback
                WHERE file_id=? AND is_deleted=0
                """,
                (rs, i) -> new Object[]{
                        rs.getString("column_name"),
                        rs.getString("kind"),
                        rs.getString("metadata"),
                        fromBlob(rs.getBytes("embedding"))
                }, fileId);

        return rankByCosineSimilarity(rows, queryEmbeddings, topK, "schema");
    }

    @Override
    public List<SearchHit> searchCells(String fileId, List<float[]> queryEmbeddings, int topK) {
        List<Object[]> rows = jdbc.query("""
                SELECT column_name, cell_value, frequency, embedding FROM cell_vectors_fallback
                WHERE file_id=? AND is_deleted=0
                """,
                (rs, i) -> new Object[]{
                        rs.getString("column_name"),
                        rs.getString("cell_value"),
                        rs.getInt("frequency"),
                        fromBlob(rs.getBytes("embedding"))
                }, fileId);

        return rankByCosineSimilarity(rows, queryEmbeddings, topK, "cell");
    }

    // ─── Helpers ──────────────────────────────────────────────────────────────

    private List<SearchHit> rankByCosineSimilarity(
            List<Object[]> rows, List<float[]> queryEmbeddings, int topK, String source) {

        // For each row, compute best similarity across all query embeddings
        Map<String, SearchHit> best = new LinkedHashMap<>();

        for (Object[] row : rows) {
            float[] rowEmbedding = (float[]) row[row.length - 1];
            String key = source.equals("schema")
                    ? (String) row[0]  // column_name
                    : row[0] + "::" + row[1];  // column_name::cell_value

            double bestDist = Double.MAX_VALUE;
            for (float[] qEmb : queryEmbeddings) {
                double dist = cosineDistance(qEmb, rowEmbedding);
                if (dist < bestDist) {
                    bestDist = dist;
                }
            }

            SearchHit hit = new SearchHit();
            hit.setSource(source);
            hit.setDistance(bestDist);

            if ("schema".equals(source)) {
                hit.setColumnName((String) row[0]);
                hit.setKind((String) row[1]);
                hit.setMetadata((String) row[2]);
            } else {
                hit.setColumnName((String) row[0]);
                hit.setCellValue((String) row[1]);
                hit.setFrequency((Integer) row[2]);
            }

            if (!best.containsKey(key) || bestDist < best.get(key).getDistance()) {
                best.put(key, hit);
            }
        }

        return best.values().stream()
                .sorted(Comparator.comparingDouble(SearchHit::getDistance))
                .limit(topK)
                .toList();
    }

    /** Cosine distance = 1 - cosine_similarity. Range [0, 2]. */
    private double cosineDistance(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length) {
            return 2.0;
        }
        double dot = 0;
        double normA = 0;
        double normB = 0;
        for (int i = 0; i < a.length; i++) {
            dot += (double) a[i] * b[i];
            normA += (double) a[i] * a[i];
            normB += (double) b[i] * b[i];
        }
        double denom = Math.sqrt(normA) * Math.sqrt(normB);
        if (denom == 0) {
            return 2.0;
        }
        return 1.0 - (dot / denom);
    }

    /** float[] → little-endian byte[] for BLOB storage */
    private byte[] toBlob(float[] embedding) {
        if (embedding == null) {
            return new byte[0];
        }
        ByteBuffer buf = ByteBuffer.allocate(embedding.length * 4)
                .order(ByteOrder.LITTLE_ENDIAN);
        for (float f : embedding) {
            buf.putFloat(f);
        }
        return buf.array();
    }

    /** little-endian byte[] → float[] */
    private float[] fromBlob(byte[] blob) {
        if (blob == null || blob.length == 0) {
            return new float[0];
        }
        ByteBuffer buf = ByteBuffer.wrap(blob).order(ByteOrder.LITTLE_ENDIAN);
        float[] arr = new float[blob.length / 4];
        for (int i = 0; i < arr.length; i++) {
            arr[i] = buf.getFloat();
        }
        return arr;
    }
}
