package com.tablerag.model;

import lombok.Data;
import java.util.List;
import java.util.Map;

@Data
public class ParsedTable {

    /** SHA-256(file bytes)[:16] - used as collection prefix in vector store */
    private String fileId;

    /** Sheet name */
    private String sheetName;

    /** Profiled columns */
    private List<ColumnProfile> columns;

    /**
      * All data rows as ordered maps: column name -> cell value (as String).
      * Populated during ingestion for H2/SQL loading; may be null after indexing.
      */
    private List<Map<String, String>> rows;
}
