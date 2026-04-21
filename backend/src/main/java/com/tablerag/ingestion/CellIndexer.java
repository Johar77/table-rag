package com.tablerag.ingestion;

import com.tablerag.config.AppProperties;
import com.tablerag.model.ColumnProfile;
import com.tablerag.retrieval.VectorStore;
import com.tablerag.retrieval.VectorStore.CellRecord;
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
public class CellIndexer {

    private static final int EMBED_BATCH_SIZE = 512;

    private final EmbeddingModel embeddingModel;
    private final VectorStore vectorStore;
    private final AppProperties props;

    /**
      * Extracts distinct (column, value) pairs per column, applies budget truncation,
      * embeds them, and inserts into the vector store.
      *
      * Document text = "{columnName}: {value}" (per paper).
      *
      * @param fileId  file identifier
      * @param columns profiled columns (for column metadata)
      * @param rows    all data rows as column name -> string value maps
      */
    public void index(String fileId, List<ColumnProfile> columns, List<Map<String, String>> rows) {
        log.debug("Indexing cell values for fileId={}", fileId);

        List<CellRecord> allRecords = new ArrayList<>();

        for (ColumnProfile col : columns) {
            // Count frequencies of distinct non-null values
            Map<String, Integer> freqMap = new LinkedHashMap<>();
            for (Map<String, String> row : rows) {
                String val = row.get(col.getName());
                if (val != null && !val.isBlank()) {
                    freqMap.merge(val, 1, Integer::sum);
                }
            }

            // Sort by frequency descending, apply budget truncation
            List<Map.Entry<String, Integer>> sorted = new ArrayList<>(freqMap.entrySet());
            sorted.sort(Map.Entry.<String, Integer>comparingByValue().reversed());

            int budget = props.getCellBudgetB();
            if (sorted.size() > budget) {
                sorted = sorted.subList(0, budget);
                log.debug("Column '{}' truncated to {} distinct values (budget)", col.getName(), budget);
            }

            for (Map.Entry<String, Integer> entry : sorted) {
                CellRecord rec = new CellRecord();
                rec.setFileId(fileId);
                rec.setColumnName(col.getName());
                rec.setCellValue(entry.getKey());
                rec.setFrequency(entry.getValue());
                // text to embed: "columnName: value"
                rec.setEmbedText(col.getName() + ": " + entry.getKey());
                allRecords.add(rec);
            }
        }

        log.debug("Total cell records to embed: {}", allRecords.size());

        // Embed in batches
        for (int start = 0; start < allRecords.size(); start += EMBED_BATCH_SIZE) {
            int end = Math.min(start + EMBED_BATCH_SIZE, allRecords.size());
            List<CellRecord> batch = allRecords.subList(start, end);
            List<String> texts = batch.stream().map(CellRecord::getEmbedText).toList();
            List<float[]> embeddings = embedBatch(texts);
            for (int i = 0; i < batch.size(); i++) {
                batch.get(i).setEmbedding(embeddings.get(i));
            }
            log.debug("Embedded cell batch {}/{}", end, allRecords.size());
        }

        vectorStore.insertCells(fileId, allRecords);
        log.debug("Cell indexing done for fileId={}: {} records", fileId, allRecords.size());
    }

    private List<float[]> embedBatch(List<String> texts) {
        return embeddingModel.embed(texts);
    }
}
