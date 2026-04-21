package com.tablerag.config;

import com.tablerag.retrieval.InMemoryVectorStore;
import com.tablerag.retrieval.SqliteVecStore;
import com.tablerag.retrieval.VectorStore;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

@Slf4j
@Configuration
public class AiConfig {

    /**
      * Selects the VectorStore implementation at startup.
      * Tries SqliteVecStore first; falls back to InMemoryVectorStore if sqlite-vec is not available.
      *
      * Note: DatabaseConfig runs @PostConstruct before this bean is created,
      * so the vec0 tables already exist if the extension loaded successfully.
      */
    @Bean
    public VectorStore vectorStore(JdbcTemplate jdbc, EmbeddingModel embeddingModel,
            AppProperties props) {
        // Probe whether sqlite-vec is loaded by querying the vec0 table.
        // DatabaseConfig.initSchema() (@PostConstruct) already ran at this point,
        // so schema_vec exists iff the extension loaded successfully at startup.
        try {
            jdbc.queryForObject("SELECT count(*) FROM schema_vec LIMIT 1", Integer.class);
            log.info("Using SqliteVecStore (sqlite-vec extension active)");
            // Pass the extension path so SqliteVecStore can reload it after HikariCP
            // connection refresh (maxLifetime default = 30 min).
            return new SqliteVecStore(jdbc, embeddingModel, props.getSqliteVecPath());
        } catch (Exception e) {
            log.info("Using InMemoryVectorStore (sqlite-vec not available)");
            return new InMemoryVectorStore(jdbc, embeddingModel);
        }
    }
}
