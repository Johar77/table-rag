package com.tablerag.model.dto;

import lombok.Data;

import java.util.List;

/**
 * Column info returned in file list/detail responses.
 * Maps from schema_vectors_fallback.metadata JSON.
 */
@Data
public class ColumnInfoDTO {

    /** Column name */
    private String name;

    /** Data kind: numeric / datetime / categorical / text */
    private String kind;

    /** Human-readable dtype string */
    private String dtype;

    /** Min value string (numeric/datetime columns only) */
    private String min;

    /** Max value string (numeric/datetime columns only) */
    private String max;

    /** Top frequent values (categorical columns only) */
    private List<String> topValues;
}
