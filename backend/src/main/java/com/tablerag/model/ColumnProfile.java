package com.tablerag.model;

import lombok.Data;
import java.util.List;

@Data
public class ColumnProfile {

    public enum Kind {
        NUMERIC, DATETIME, CATEGORICAL, TEXT
    }

    private String name;
    private Kind kind;
    private String dtypeStr;

    // For NUMERIC / DATETIME columns
    private String minVal;
    private String maxVal;

    // For CATEGORICAL columns
    private List<String> topValues;

    private int nullCount;
    private int totalCount;
}
