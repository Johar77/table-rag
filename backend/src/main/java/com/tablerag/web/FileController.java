package com.tablerag.web;

import com.tablerag.model.dto.FileDetailDTO;
import com.tablerag.model.dto.FileListItemDTO;
import com.tablerag.service.FileService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * REST controller for file management endpoints.
 * Responsibility: parameter validation → delegate to {@link FileService} → map response.
 * No business logic lives here.
 */
@Slf4j
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class FileController {

    private static final Pattern VALID_FILE_ID = Pattern.compile("[0-9a-f]{16}");

    private final FileService fileService;

    /**
     * GET /api/files
     * Returns all active uploaded files ordered by upload time descending.
     */
    @GetMapping("/files")
    public ResponseEntity<List<FileListItemDTO>> listFiles() {
        try {
            return ResponseEntity.ok(fileService.listFiles());
        } catch (Exception e) {
            log.error("Failed to list files", e);
            return ResponseEntity.internalServerError().build();
        }
    }

    /**
     * GET /api/files/{fileId}/detail
     * Returns column info + first 50 data rows for the given file.
     */
    @GetMapping("/files/{fileId}/detail")
    public ResponseEntity<FileDetailDTO> getFileDetail(@PathVariable String fileId) {
        if (!VALID_FILE_ID.matcher(fileId).matches()) {
            return ResponseEntity.badRequest().build();
        }
        try {
            FileDetailDTO detail = fileService.getFileDetail(fileId);
            if (detail == null) {
                return ResponseEntity.notFound().build();
            }
            return ResponseEntity.ok(detail);
        } catch (Exception e) {
            log.error("Failed to get file detail: fileId={}", fileId, e);
            return ResponseEntity.internalServerError().build();
        }
    }

    /**
     * GET /api/files/{fileId}/status
     * Returns the lifecycle status of the file: ACTIVE or UPDATING.
     * Used by the frontend to poll until a hot-update completes.
     */
    @GetMapping("/files/{fileId}/status")
    public ResponseEntity<Map<String, String>> getFileStatus(@PathVariable String fileId) {
        if (!VALID_FILE_ID.matcher(fileId).matches()) {
            return ResponseEntity.badRequest().build();
        }
        String status = fileService.getFileStatus(fileId);
        if (status == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(Map.of("fileId", fileId, "status", status));
    }

    /**
     * PUT /api/files/{fileId}
     * Uploads a new version of an existing document and re-indexes it in the background.
     * The old version stays fully queryable until indexing completes and the atomic swap runs.
     * Returns 202 Accepted immediately; poll GET /api/files/{fileId}/status to track progress.
     *
     * <p>Form params:
     * <ul>
     *   <li>{@code file} — new Excel file (.xlsx / .xls)</li>
     *   <li>{@code sheetIndex} — zero-based sheet index (default 0)</li>
     * </ul>
     */
    @PutMapping("/files/{fileId}")
    public ResponseEntity<Map<String, Object>> updateFile(
            @PathVariable String fileId,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "sheetIndex", defaultValue = "0") int sheetIndex) {

        if (!VALID_FILE_ID.matcher(fileId).matches()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid fileId"));
        }
        if (file.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "No file provided"));
        }
        String name = file.getOriginalFilename();
        if (name == null || !name.endsWith(".xlsx") && !name.endsWith(".xls")) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Only .xlsx and .xls files are supported"));
        }

        try {
            log.info("Update request: fileId={}, newFile={}", fileId, name);
            FileService.UpdateResult result = fileService.updateFile(fileId, file, sheetIndex);
            return switch (result) {
                case ACCEPTED -> ResponseEntity.accepted()
                        .body(Map.of("message", "Update started", "fileId", fileId));
                case NO_CHANGE -> ResponseEntity.ok()
                        .body(Map.of("message", "File content unchanged", "fileId", fileId));
                case NOT_FOUND -> ResponseEntity.notFound().build();
                case CONFLICT -> ResponseEntity.status(409)
                        .body(Map.of("error", "Another update is already in progress"));
                case BAD_REQUEST -> ResponseEntity.badRequest()
                        .body(Map.of("error", "Invalid request"));
            };
        } catch (Exception e) {
            log.error("Update failed: fileId={}", fileId, e);
            return ResponseEntity.internalServerError()
                    .body(Map.of("error", "Update processing failed"));
        }
    }

    /**
     * DELETE /api/files/{fileId}
     * Logically deletes the file record and removes the file from disk.
     */
    @DeleteMapping("/files/{fileId}")
    public ResponseEntity<Map<String, String>> deleteFile(@PathVariable String fileId) {
        if (!VALID_FILE_ID.matcher(fileId).matches()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid fileId"));
        }
        try {
            boolean deleted = fileService.deleteFile(fileId);
            if (!deleted) {
                return ResponseEntity.notFound().build();
            }
            return ResponseEntity.ok(Map.of("message", "File deleted"));
        } catch (Exception e) {
            log.error("Failed to delete file: fileId={}", fileId, e);
            return ResponseEntity.internalServerError()
                    .body(Map.of("error", "Delete failed"));
        }
    }
}
