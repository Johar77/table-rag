package com.tablerag.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import lombok.Data;

@Data
@Component
@ConfigurationProperties(prefix = "tablerag")
public class AppProperties {

    /** Max distinct cell values to embed per column (paper uses 10,000) */
    private int cellBudgetB = 10000;

    /** Top-K results per query per vector collection */
    private int retrievalTopK = 5;

    /** Max ReAct iterations before forcing final answer */
    private int maxReactIterations = 6;

    /** Directory for uploaded Excel files */
    private String uploadDir = "./uploads";

    /** Path to the SQLite database file */
    private String dbPath = "./data/tablerag.db";

    /**
      * Path to the sqlite-vec extension (no file extension suffix).
      * SQLite automatically appends .dll / .so / .dylib based on OS.
      * Download from: https://github.com/asg017/sqlite-vec/releases
      */
    private String sqliteVecPath = "./lib/vec0";
}
