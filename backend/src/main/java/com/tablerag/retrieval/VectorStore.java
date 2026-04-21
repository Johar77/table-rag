package com.tablerag.retrieval;

import lombok.Data;
import java.util.List;

/**
  * Abstraction over the vector storage backend.
  * Two implementations: SqliteVecStore (preferred) and InMemoryVectorStore (fallback).
  */
public interface VectorStore {

    void insertSchema(String fileId, List<SchemaRecord> records);

    void insertCells(String fileId, List<CellRecord> records);

    /**
      * Searches schema vectors for the given fileId.
      *
      * @param fileId          file to search within
      * @param queryEmbeddings one embedding per expanded query
      * @param topK            max results to return (after dedup across all queries)
      * @return hits sorted by ascending distance (closest first)
      */
    List<SearchHit> searchSchema(String fileId, List<float[]> queryEmbeddings, int topK);

    /**
      * Searches cell vectors for the given fileId.
      */
    List<SearchHit> searchCells(String fileId, List<float[]> queryEmbeddings, int topK);

    // ─── Record types ─────────────────────────────────────────────────────────

    @Data
    class SchemaRecord {
        private String fileId;
        private String columnName;
        private String kind;
        private String metadata;   // JSON string
        private float[] embedding;
    }

    @Data
    class CellRecord {
        private String fileId;
        private String columnName;
        private String cellValue;
        private int frequency;
        private String embedText;  // "{columnName}: {cellValue}" - used during indexing only
        private float[] embedding;
    }

    @Data
    class SearchHit {
        private String source;       // "schema" or "cell"
        private String fileId;
        private String columnName;
        private String kind;         // schema only
        private String metadata;     // schema only (JSON)
        private String cellValue;    // cell only
        private Integer frequency;   // cell only
        private double distance;     // lower = more similar

        /** Human-readable document text for prompt construction */
        public String toDocument() {
            if ("schema".equals(source)) {
                return columnName;
            } else {
                return columnName + ": " + cellValue;
            }
        }
    }
}
