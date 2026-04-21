package com.tablerag.web;

import com.tablerag.model.ColumnProfile;
import com.tablerag.model.ParsedTable;
import com.tablerag.model.po.FilePO;
import com.tablerag.service.IngestionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * REST controller for file upload.
 * Responsibility: parameter validation → delegate to {@link IngestionService} → map response.
 * No business logic lives here.
 */
@Slf4j
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class UploadController {

    private final IngestionService ingestionService;

    /**
     * POST /api/upload
     * Accepts an Excel file, indexes it, and returns file metadata + column info.
     *
     * Form params:
     *   file       - MultipartFile (.xlsx or .xls, max 50 MB)
     *   sheetIndex - zero-based sheet index (default 0)
     */
    @PostMapping("/upload")
    public ResponseEntity<?> upload(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "sheetIndex", defaultValue = "0") int sheetIndex
    ) {
        // Parameter validation
        if (file.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "No file provided"));
        }
        String originalName = file.getOriginalFilename();
        if (originalName == null
                || !originalName.endsWith(".xlsx") && !originalName.endsWith(".xls")) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Only .xlsx and .xls files are supported"));
        }

        // Delegate to service
        try {
            log.info("Upload request: file={}, sheet={}", originalName, sheetIndex);
            IngestionService.IngestionResult result = ingestionService.ingest(file, sheetIndex);
            return ResponseEntity.ok(buildResponse(result.filePO(), result.table()));
        } catch (Exception e) {
            log.error("Upload failed: file={}", originalName, e);
            return ResponseEntity.internalServerError()
                    .body(Map.of("error", "Upload processing failed"));
        }
    }

    private Map<String, Object> buildResponse(FilePO filePO, ParsedTable table) {
        List<Map<String, Object>> columns = table.getColumns().stream()
                .map(this::toColumnMap)
                .toList();

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("fileId", filePO.getFileId());
        resp.put("originalName", filePO.getOriginalName());
        resp.put("sheetName", filePO.getSheetName());
        resp.put("rowCount", filePO.getRowCount() != null ? filePO.getRowCount() : 0);
        resp.put("colCount", filePO.getColCount() != null ? filePO.getColCount() : 0);
        resp.put("columns", columns);
        return resp;
    }

    private Map<String, Object> toColumnMap(ColumnProfile col) {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("name", col.getName());
        info.put("kind", col.getKind().name().toLowerCase());
        info.put("dtype", col.getDtypeStr());
        if (col.getMinVal() != null) {
            info.put("min", col.getMinVal());
        }
        if (col.getMaxVal() != null) {
            info.put("max", col.getMaxVal());
        }
        if (col.getTopValues() != null) {
            info.put("topValues", col.getTopValues());
        }
        return info;
    }
}
