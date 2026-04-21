package com.tablerag.model.dto;

import lombok.Data;

/**
 * Summary record for one uploaded file, used in GET /api/files response.
 */
@Data
public class FileListItemDTO {

    /** Business unique key (SHA-256 prefix, 16 hex chars) */
    private String fileId;

    /** Original filename as uploaded */
    private String originalName;

    /** Sheet name that was indexed */
    private String sheetName;

    /** Data row count, null if indexing not yet complete */
    private Integer rowCount;

    /** Column count, null if indexing not yet complete */
    private Integer colCount;

    /** Upload timestamp formatted as yyyy-MM-dd HH:mm:ss */
    private String createTime;

    /** ACTIVE or UPDATING (new version being indexed in background) */
    private String status;
}
