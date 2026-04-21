package com.tablerag.model.dto;

import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * Full detail for one uploaded file: column info + data preview rows.
 * Used in GET /api/files/{fileId}/detail response.
 */
@Data
public class FileDetailDTO {

    private String fileId;
    private String originalName;
    private String sheetName;
    private Integer rowCount;
    private Integer colCount;

    /** Analysed column list, one entry per column */
    private List<ColumnInfoDTO> columns;

    /**
     * Data preview — at most 50 rows from data_{fileId}.
     * All values are strings (Excel data is stored as TEXT in SQLite).
     */
    private List<Map<String, String>> rows;
}
