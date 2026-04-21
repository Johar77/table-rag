package com.tablerag.ingestion;

import com.alibaba.excel.EasyExcel;
import com.tablerag.model.ColumnProfile;
import com.tablerag.model.ColumnProfile.Kind;
import com.tablerag.model.ParsedTable;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Date;
import java.util.DoubleSummaryStatistics;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Component
public class ExcelParser {

    private static final DateTimeFormatter ISO_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /**
      * Parses one sheet from an Excel file.
      *
      * @param filePath  absolute path to the .xlsx file
      * @param sheetIndex 0-based sheet index
      * @return ParsedTable with columns profiled and rows as String maps
      */
    public ParsedTable parse(String filePath, int sheetIndex) {
        log.debug("Parsing Excel: {} sheet={}", filePath, sheetIndex);

        // Read header row (headRowNumber=0 means no rows are skipped, row 0 is data)
        List<Map<Integer, Object>> rawHead = EasyExcel.read(filePath)
                .sheet(sheetIndex)
                .headRowNumber(0)
                .doReadSync();

        if (rawHead.isEmpty()) {
            throw new IllegalArgumentException("Excel file is empty or has no header row: " + filePath);
        }

        // First row contains headers
        Map<Integer, Object> headerRow = rawHead.get(0);
        List<String> headers = new ArrayList<>();
        for (int i = 0; i < headerRow.size(); i++) {
            Object h = headerRow.get(i);
            headers.add(h != null ? h.toString().trim() : "column_" + i);
        }

        // Read data rows (skip header row)
        List<Map<Integer, Object>> rawData = EasyExcel.read(filePath)
                .sheet(sheetIndex)
                .headRowNumber(1)
                .doReadSync();

        // Convert to named maps with String values
        List<Map<String, String>> rows = new ArrayList<>(rawData.size());
        for (Map<Integer, Object> rawRow : rawData) {
            Map<String, String> row = new LinkedHashMap<>();
            for (int i = 0; i < headers.size(); i++) {
                Object val = rawRow.get(i);
                row.put(headers.get(i), val == null ? null : formatValue(val));
            }
            rows.add(row);
        }

        // Build column profiles
        List<ColumnProfile> columns = new ArrayList<>();
        for (String header : headers) {
            columns.add(profileColumn(header, rows));
        }

        String fileId = computeFileId(filePath);

        ParsedTable table = new ParsedTable();
        table.setFileId(fileId);
        table.setSheetName("Sheet" + (sheetIndex + 1));
        table.setColumns(columns);
        table.setRows(rows);

        log.debug("Parsed {} columns, {} rows, fileId={}", columns.size(), rows.size(), fileId);
        return table;
    }

    private ColumnProfile profileColumn(String name, List<Map<String, String>> rows) {
        ColumnProfile p = new ColumnProfile();
        p.setName(name);
        p.setTotalCount(rows.size());

        List<String> nonNull = new ArrayList<>();
        for (Map<String, String> row : rows) {
            String v = row.get(name);
            if (v != null && !v.isBlank()) {
                nonNull.add(v);
            }
        }
        p.setNullCount(rows.size() - nonNull.size());

        if (nonNull.isEmpty()) {
            p.setKind(Kind.TEXT);
            p.setDtypeStr("text");
            return p;
        }

        // Try NUMERIC
        if (isAllNumeric(nonNull)) {
            p.setKind(Kind.NUMERIC);
            p.setDtypeStr("numeric");
            DoubleSummaryStatistics stats = nonNull.stream()
                    .mapToDouble(Double::parseDouble)
                    .summaryStatistics();
            p.setMinVal(String.valueOf(stats.getMin()));
            p.setMaxVal(String.valueOf(stats.getMax()));
            return p;
        }

        // Try DATETIME
        if (isAllDatetime(nonNull)) {
            p.setKind(Kind.DATETIME);
            p.setDtypeStr("datetime");
            List<String> sorted = nonNull.stream().sorted().toList();
            p.setMinVal(sorted.get(0));
            p.setMaxVal(sorted.get(sorted.size() - 1));
            return p;
        }

        // CATEGORICAL heuristic: distinct <= 50 or ratio < 0.5
        long distinct = nonNull.stream().distinct().count();
        if (distinct <= 50 || (double) distinct / nonNull.size() < 0.5) {
            p.setKind(Kind.CATEGORICAL);
            p.setDtypeStr("categorical");
            // Count frequency and take top 3
            Map<String, Long> freq = new LinkedHashMap<>();
            for (String v : nonNull) {
                freq.merge(v, 1L, Long::sum);
            }
            List<String> top3 = freq.entrySet().stream()
                    .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                    .limit(3)
                    .map(Map.Entry::getKey)
                    .toList();
            p.setTopValues(top3);
            return p;
        }

        // TEXT fallback
        p.setKind(Kind.TEXT);
        p.setDtypeStr("text");
        return p;
    }

    private boolean isAllNumeric(List<String> values) {
        for (String v : values) {
            try {
                Double.parseDouble(v);
            } catch (NumberFormatException e) {
                return false;
            }
        }
        return true;
    }

    private boolean isAllDatetime(List<String> values) {
        // Accept ISO date/datetime patterns
        String[] patterns = {
            "\\d{4}-\\d{2}-\\d{2}",
            "\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}",
            "\\d{4}/\\d{2}/\\d{2}",
            "\\d{2}/\\d{2}/\\d{4}"
        };
        for (String v : values) {
            boolean matched = false;
            for (String pattern : patterns) {
                if (v.matches(pattern)) {
                    matched = true;
                    break;
                }
            }
            if (!matched) {
                return false;
            }
        }
        return true;
    }

    private String formatValue(Object val) {
        if (val instanceof Date date) {
            return LocalDateTime.ofInstant(date.toInstant(), ZoneId.systemDefault()).format(ISO_FMT);
        }
        return val.toString();
    }

    private String computeFileId(String filePath) {
        try {
            byte[] bytes = java.nio.file.Files.readAllBytes(java.nio.file.Path.of(filePath));
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(bytes);
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 8; i++) {  // 16 hex chars = 8 bytes
                sb.append(String.format("%02x", hash[i]));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new RuntimeException("Failed to compute file hash: " + filePath, e);
        }
    }
}
