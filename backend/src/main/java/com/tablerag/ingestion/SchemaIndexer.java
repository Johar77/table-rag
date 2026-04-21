package com.tablerag.ingestion;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tablerag.model.ColumnProfile;
import com.tablerag.retrieval.VectorStore;
import com.tablerag.retrieval.VectorStore.SchemaRecord;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class SchemaIndexer {

    private final EmbeddingModel embeddingModel;
    private final VectorStore vectorStore;
    private final ObjectMapper objectMapper;

    /**
      * Embeds column names and inserts schema records into the vector store.
      * Document text = column name (as per the paper).
      *
      * @param fileId  file identifier
      * @param columns profiled columns from ExcelParser
      */
    public void index(String fileId, List<ColumnProfile> columns) {
        log.debug("Indexing {} schema columns for fileId={}", columns.size(), fileId);

        List<SchemaRecord> records = new ArrayList<>();
        List<String> texts = new ArrayList<>();

        for (ColumnProfile col : columns) {
            String text = col.getName();  // embed only the column name (per paper)
            texts.add(text);

            Map<String, Object> meta = buildMetadata(col);
            SchemaRecord rec = new SchemaRecord();
            rec.setFileId(fileId);
            rec.setColumnName(col.getName());
            rec.setKind(col.getKind().name().toLowerCase());
            rec.setMetadata(toJson(meta));
            records.add(rec);
        }

        // Batch embed all column names
        List<float[]> embeddings = embedBatch(texts);
        for (int i = 0; i < records.size(); i++) {
            records.get(i).setEmbedding(embeddings.get(i));
        }

        vectorStore.insertSchema(fileId, records);
        log.debug("Schema indexing done for fileId={}", fileId);
    }

    private Map<String, Object> buildMetadata(ColumnProfile col) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("column_name", col.getName());
        meta.put("kind", col.getKind().name().toLowerCase());
        meta.put("dtype", col.getDtypeStr());
        meta.put("null_count", col.getNullCount());
        meta.put("total_count", col.getTotalCount());
        if (col.getMinVal() != null) {
            meta.put("min_val", col.getMinVal());
        }
        if (col.getMaxVal() != null) {
            meta.put("max_val", col.getMaxVal());
        }
        if (col.getTopValues() != null && !col.getTopValues().isEmpty()) {
            meta.put("top_values", String.join(", ", col.getTopValues()));
        }
        return meta;
    }

    private List<float[]> embedBatch(List<String> texts) {
        // Spring AI M6: embed(List<String>) returns List<float[]> directly
        return embeddingModel.embed(texts);
    }

    private String toJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return "{}";
        }
    }
}
