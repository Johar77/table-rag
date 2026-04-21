package com.tablerag.model.po;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@TableName("files")
@EqualsAndHashCode(callSuper = true)
public class FilePO extends BasePO {

    /** Business unique key: first 16 hex chars of SHA-256(file bytes) — never changes after first upload */
    private String fileId;

    /** Original filename as uploaded by the user */
    private String originalName;

    /** Stored filename of the currently active version: {fileId}_{UUID8}.{ext} */
    private String storedName;

    /** Absolute storage path of the currently active file */
    private String filePath;

    /** Sheet name that was indexed */
    private String sheetName;

    /** Number of data rows (excluding header), null until indexing completes */
    private Integer rowCount;

    /** Number of columns, null until indexing completes */
    private Integer colCount;

    /**
     * Lifecycle status: ACTIVE (queryable) | UPDATING (new version indexing in background).
     * Null is treated as ACTIVE for backward compatibility.
     */
    private String status;

    /**
     * Active data table version number. The live SQLite data table is named:
     *   data_{fileId}_{currentVersion}
     * Monotonically increments with each successful update.
     */
    private Integer currentVersion;

    /**
     * SHA-256 prefix (first 16 hex chars) of the currently stored file bytes.
     * Used for NO_CHANGE detection: if the new upload hashes to the same value, skip re-indexing.
     */
    private String contentHash;
}
