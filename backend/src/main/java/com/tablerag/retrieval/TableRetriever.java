package com.tablerag.retrieval;

import com.tablerag.config.AppProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.stereotype.Component;

import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class TableRetriever {

    private final QueryExpander queryExpander;
    private final VectorStore vectorStore;
    private final EmbeddingModel embeddingModel;
    private final AppProperties props;

    public record RetrievalResult(
            List<VectorStore.SearchHit> schemaHits,
            List<VectorStore.SearchHit> cellHits,
            QueryExpander.ExpandedQuery expandedQuery
    ) { }

    /**
      * Full retrieval pipeline:
      * 1. Expand user query into schema + cell keyword lists
      * 2. Embed all keywords
      * 3. Search schema_vec and cell_vec
      * 4. Return merged, deduplicated, ranked hits
      */
    public RetrievalResult retrieve(String userQuery, String fileId) {
        log.debug("Retrieving for fileId={}, query='{}'", fileId, userQuery);

        QueryExpander.ExpandedQuery expanded = queryExpander.expand(userQuery);
        log.debug("Expanded schema queries: {}", expanded.schemaQueries());
        log.debug("Expanded cell queries: {}", expanded.cellQueries());

        List<float[]> schemaEmbeddings = embedTexts(expanded.schemaQueries());
        List<float[]> cellEmbeddings = embedTexts(expanded.cellQueries());

        int topK = props.getRetrievalTopK();
        List<VectorStore.SearchHit> schemaHits = vectorStore.searchSchema(fileId, schemaEmbeddings, topK);
        List<VectorStore.SearchHit> cellHits = vectorStore.searchCells(fileId, cellEmbeddings, topK);

        log.debug("Retrieved {} schema hits, {} cell hits", schemaHits.size(), cellHits.size());
        return new RetrievalResult(schemaHits, cellHits, expanded);
    }

    private List<float[]> embedTexts(List<String> texts) {
        return embeddingModel.embed(texts);
    }
}
