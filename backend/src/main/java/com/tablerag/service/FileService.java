package com.tablerag.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tablerag.ingestion.CellIndexer;
import com.tablerag.ingestion.ExcelParser;
import com.tablerag.ingestion.FileStorageService;
import com.tablerag.ingestion.SchemaIndexer;
import com.tablerag.ingestion.SqliteLoader;
import com.tablerag.mapper.FileMapper;
import com.tablerag.model.ColumnProfile;
import com.tablerag.model.ParsedTable;
import com.tablerag.model.dto.ColumnInfoDTO;
import com.tablerag.model.dto.FileDetailDTO;
import com.tablerag.model.dto.FileListItemDTO;
import com.tablerag.model.po.FilePO;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Business logic for file management: list, detail, deletion, and hot-update.
 *
 * <p>Hot-update strategy (zero-downtime):
 * <ul>
 *   <li>fileId is stable — it never changes after first upload.</li>
 *   <li>Data tables are versioned: {@code data_{fileId}_{currentVersion}}.</li>
 *   <li>New version is indexed into the shadow slot ({@code currentVersion + 1}).</li>
 *   <li>Vectors are indexed under the key {@code "{fileId}_shadow"}.</li>
 *   <li>A single TransactionTemplate atomically renames the shadow vectors to {@code fileId}
 *       and increments {@code current_version} — queries see either the old or new version,
 *       never an inconsistent mix.</li>
 *   <li>Old slot and old disk file are cleaned up asynchronously after the swap.</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FileService {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    /** Only [0-9a-f]{16} is valid — guards against SQL injection via table name embedding */
    private static final Pattern VALID_FILE_ID = Pattern.compile("[0-9a-f]{16}");

    private final FileMapper fileMapper;
    private final FileStorageService fileStorageService;
    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;
    private final ExcelParser excelParser;
    private final SqliteLoader sqliteLoader;
    private final SchemaIndexer schemaIndexer;
    private final CellIndexer cellIndexer;
    private final PlatformTransactionManager txManager;

    /** Single-thread pool for background re-indexing; ensures one update at a time per JVM. */
    private final ExecutorService updateExecutor = Executors.newFixedThreadPool(1,
            r -> {
                Thread t = new Thread(r, "file-update");
                t.setDaemon(true);
                return t;
            });

    @PreDestroy
    public void shutdownExecutor() {
        updateExecutor.shutdown();
    }

    // ─── Public API ───────────────────────────────────────────────────────────

    /**
     * Returns all active files ordered by upload time descending.
     */
    public List<FileListItemDTO> listFiles() {
        List<FilePO> files = fileMapper.selectList(
                new LambdaQueryWrapper<FilePO>().orderByDesc(FilePO::getCreateTime));
        return files.stream().map(this::toListItem).toList();
    }

    /**
     * Returns column info + up to 50 data rows for the given file.
     * Returns {@code null} if the file is not found (controller maps to 404).
     */
    public FileDetailDTO getFileDetail(String fileId) {
        if (!VALID_FILE_ID.matcher(fileId).matches()) {
            return null;
        }
        FilePO file = fileStorageService.findByFileId(fileId);
        if (file == null) {
            return null;
        }

        List<ColumnInfoDTO> columns = jdbc.query(
                "SELECT column_name, kind, metadata"
                        + " FROM schema_vectors_fallback"
                        + " WHERE file_id = ? AND is_deleted = 0",
                (rs, i) -> parseColumn(
                        rs.getString("column_name"),
                        rs.getString("kind"),
                        rs.getString("metadata")),
                fileId);

        // Use versioned table name so detail always reflects the active slot
        int version = file.getCurrentVersion() != null ? file.getCurrentVersion() : 1;
        String tableName = "data_" + fileId + "_" + version;

        List<Map<String, String>> rows = new ArrayList<>();
        try {
            List<Map<String, Object>> rawRows = jdbc.queryForList(
                    "SELECT * FROM \"" + tableName + "\" LIMIT 50");
            for (Map<String, Object> raw : rawRows) {
                Map<String, String> row = new LinkedHashMap<>();
                raw.forEach((k, v) -> row.put(k, v != null ? v.toString() : ""));
                rows.add(row);
            }
        } catch (Exception e) {
            log.warn("Could not query data table: tableName={}, reason={}", tableName, e.getMessage());
        }

        FileDetailDTO dto = new FileDetailDTO();
        dto.setFileId(file.getFileId());
        dto.setOriginalName(file.getOriginalName());
        dto.setSheetName(file.getSheetName());
        dto.setRowCount(file.getRowCount());
        dto.setColCount(file.getColCount());
        dto.setColumns(columns);
        dto.setRows(rows);
        return dto;
    }

    /**
     * Logically deletes the file record and removes the file from disk.
     *
     * @return {@code true} if deleted, {@code false} if not found
     */
    public boolean deleteFile(String fileId) {
        if (!VALID_FILE_ID.matcher(fileId).matches()) {
            return false;
        }
        FilePO file = fileStorageService.findByFileId(fileId);
        if (file == null) {
            return false;
        }

        // Logical delete via @TableLogic — executes UPDATE SET is_deleted=1
        fileMapper.deleteById(file.getId());

        // Physical delete from disk
        try {
            Files.deleteIfExists(Path.of(file.getFilePath()));
        } catch (Exception e) {
            log.warn("Could not delete file from disk: fileId={}", fileId, e);
        }

        log.info("File deleted: fileId={}, name={}", fileId, file.getOriginalName());
        return true;
    }

    /**
     * Returns the lifecycle status of a file: {@code "ACTIVE"}, {@code "UPDATING"},
     * or {@code null} if the fileId is not found.
     */
    public String getFileStatus(String fileId) {
        if (!VALID_FILE_ID.matcher(fileId).matches()) {
            return null;
        }
        FilePO file = fileStorageService.findByFileId(fileId);
        if (file == null) {
            return null;
        }
        return file.getStatus() != null ? file.getStatus() : "ACTIVE";
    }

    /**
     * Starts a hot-update for an existing document.
     * The new version is indexed into a shadow slot in the background; the old version
     * remains fully queryable (same fileId, same data table) until the atomic swap completes.
     *
     * <p>Flow:
     * <ol>
     *   <li>Validate old record exists and is ACTIVE.</li>
     *   <li>Compute new content hash; return NO_CHANGE if content is identical.</li>
     *   <li>Save new file bytes to disk (new stored_name, old fileId).</li>
     *   <li>CAS-update old record to UPDATING (returns CONFLICT on race).</li>
     *   <li>Submit background task: index shadow → atomic swap → cleanup old slot.</li>
     * </ol>
     *
     * @param fileId     stable 16-char hex id of the document to update
     * @param file       new Excel file
     * @param sheetIndex zero-based sheet index
     * @return UpdateResult describing the outcome
     */
    public UpdateResult updateFile(String fileId, MultipartFile file,
                                   int sheetIndex) throws IOException {
        if (!VALID_FILE_ID.matcher(fileId).matches()) {
            return UpdateResult.BAD_REQUEST;
        }
        FilePO record = fileStorageService.findByFileId(fileId);
        if (record == null) {
            return UpdateResult.NOT_FOUND;
        }
        if ("UPDATING".equals(record.getStatus())) {
            return UpdateResult.CONFLICT;
        }

        byte[] bytes = file.getBytes();
        String newHash = fileStorageService.computeFileId(bytes);

        // Content unchanged — nothing to do
        String currentHash = record.getContentHash() != null ? record.getContentHash() : record.getFileId();
        if (newHash.equals(currentHash)) {
            return UpdateResult.NO_CHANGE;
        }

        // Save new file bytes to disk; the files table row and fileId are unchanged
        Path newFilePath = fileStorageService.saveNewVersion(record, bytes, newHash);

        // CAS: only mark UPDATING if still ACTIVE — guards against concurrent calls
        String casSql = "UPDATE files SET status='UPDATING', update_time=datetime('now')"
                + " WHERE file_id=? AND (status='ACTIVE' OR status IS NULL) AND is_deleted=0";
        int affected = jdbc.update(casSql, fileId);

        if (affected == 0) {
            // Race condition: another request already started an update
            try {
                Files.deleteIfExists(newFilePath);
            } catch (Exception ex) {
                log.warn("Could not delete new file after CAS failure: {}", newFilePath, ex);
            }
            return UpdateResult.CONFLICT;
        }

        int shadowVersion = (record.getCurrentVersion() != null ? record.getCurrentVersion() : 1) + 1;
        String shadowKey = fileId + "_shadow";
        String oldFilePath = record.getFilePath();

        log.info("Hot-update started: fileId={}, version={}->{}", fileId,
                record.getCurrentVersion(), shadowVersion);

        updateExecutor.submit(() ->
                doIndexAndSwap(fileId, shadowVersion, newHash, newFilePath, oldFilePath, sheetIndex, shadowKey));

        return UpdateResult.ACCEPTED;
    }

    // ─── Background indexing ──────────────────────────────────────────────────

    private void doIndexAndSwap(String fileId, int shadowVersion, String newHash,
                                Path newFilePath, String oldFilePath,
                                int sheetIndex, String shadowKey) {
        String shadowTable = "data_" + fileId + "_" + shadowVersion;
        try {
            ParsedTable table = excelParser.parse(newFilePath.toString(), sheetIndex);

            List<String> colNames = table.getColumns().stream()
                    .map(ColumnProfile::getName)
                    .collect(Collectors.toList());

            // Index new data into shadow slot — old slot is untouched
            sqliteLoader.load(shadowTable, colNames, table.getRows());
            schemaIndexer.index(shadowKey, table.getColumns());
            cellIndexer.index(shadowKey, table.getColumns(), table.getRows());

            atomicSwap(fileId, shadowVersion, newHash, newFilePath,
                    table.getSheetName(), table.getRows().size(), table.getColumns().size(), shadowKey);

            // Async cleanup of the now-inactive old slot
            int oldVersion = shadowVersion - 1;
            cleanupOld(fileId, oldVersion, oldFilePath);

            log.info("Hot-update complete: fileId={}, version={}", fileId, shadowVersion);
        } catch (Exception e) {
            log.error("Hot-update failed: fileId={}, shadowVersion={}", fileId, shadowVersion, e);
            rollbackUpdate(fileId, shadowTable, shadowKey, newFilePath);
        }
    }

    /**
     * Atomically:
     * 1. Renames shadow vectors (file_id='{fileId}_shadow') to the live key (file_id='{fileId}').
     * 2. Increments current_version and updates metadata in the files row.
     *
     * Both operations are inside a single JDBC transaction, so queries always see a consistent pair
     * of (vector data, table name).
     */
    private void atomicSwap(String fileId, int shadowVersion, String newHash,
                            Path newFilePath, String sheetName, int rows, int cols,
                            String shadowKey) {
        new TransactionTemplate(txManager).execute(status -> {
            // Rename shadow vectors to the live key (DELETE old + RENAME shadow)
            jdbc.update("DELETE FROM schema_vectors_fallback WHERE file_id=?", fileId);
            jdbc.update("UPDATE schema_vectors_fallback SET file_id=? WHERE file_id=?",
                    fileId, shadowKey);
            jdbc.update("DELETE FROM cell_vectors_fallback WHERE file_id=?", fileId);
            jdbc.update("UPDATE cell_vectors_fallback SET file_id=? WHERE file_id=?",
                    fileId, shadowKey);

            // Advance the active data table slot and update file metadata
            jdbc.update(
                    "UPDATE files SET current_version=?, content_hash=?, status='ACTIVE',"
                            + " sheet_name=?, row_count=?, col_count=?,"
                            + " stored_name=?, file_path=?,"
                            + " update_time=datetime('now') WHERE file_id=?",
                    shadowVersion, newHash, sheetName, rows, cols,
                    newFilePath.getFileName().toString(), newFilePath.toAbsolutePath().toString(),
                    fileId);
            return null;
        });
        log.debug("Atomic swap done: fileId={}, now version={}", fileId, shadowVersion);
    }

    private void rollbackUpdate(String fileId, String shadowTable,
                                String shadowKey, Path newFilePath) {
        // Restore ACTIVE status so the document remains queryable
        try {
            jdbc.update("UPDATE files SET status='ACTIVE', update_time=datetime('now') WHERE file_id=?",
                    fileId);
        } catch (Exception e) {
            log.error("Rollback: failed to restore ACTIVE status: fileId={}", fileId, e);
        }
        // Clean up partially-indexed shadow data
        try {
            jdbc.execute("DROP TABLE IF EXISTS \"" + shadowTable + "\"");
            jdbc.update("DELETE FROM schema_vectors_fallback WHERE file_id=?", shadowKey);
            jdbc.update("DELETE FROM cell_vectors_fallback WHERE file_id=?", shadowKey);
        } catch (Exception e) {
            log.warn("Rollback: partial shadow cleanup failed: shadowTable={}", shadowTable, e);
        }
        // Remove the newly saved disk file
        try {
            Files.deleteIfExists(newFilePath);
        } catch (Exception e) {
            log.warn("Rollback: could not delete new file: {}", newFilePath, e);
        }
    }

    private void cleanupOld(String fileId, int oldVersion, String oldFilePath) {
        String oldTable = "data_" + fileId + "_" + oldVersion;
        try {
            jdbc.execute("DROP TABLE IF EXISTS \"" + oldTable + "\"");
        } catch (Exception e) {
            log.warn("Cleanup: could not drop old table: {}", oldTable, e);
        }
        try {
            Files.deleteIfExists(Path.of(oldFilePath));
        } catch (Exception e) {
            log.warn("Cleanup: could not delete old file: {}", oldFilePath, e);
        }
        log.debug("Cleaned up old slot: fileId={}, version={}", fileId, oldVersion);
    }

    // ─── Mappers ──────────────────────────────────────────────────────────────

    private FileListItemDTO toListItem(FilePO po) {
        FileListItemDTO dto = new FileListItemDTO();
        dto.setFileId(po.getFileId());
        dto.setOriginalName(po.getOriginalName());
        dto.setSheetName(po.getSheetName());
        dto.setRowCount(po.getRowCount());
        dto.setColCount(po.getColCount());
        dto.setStatus(po.getStatus() != null ? po.getStatus() : "ACTIVE");
        if (po.getCreateTime() != null) {
            dto.setCreateTime(po.getCreateTime().format(FMT));
        }
        return dto;
    }

    @SuppressWarnings("unchecked")
    private ColumnInfoDTO parseColumn(String columnName, String kind, String metadata) {
        ColumnInfoDTO dto = new ColumnInfoDTO();
        dto.setName(columnName);
        dto.setKind(kind);
        try {
            Map<String, Object> meta = objectMapper.readValue(metadata, Map.class);
            dto.setDtype(str(meta, "dtype"));
            dto.setMin(str(meta, "min_val"));
            dto.setMax(str(meta, "max_val"));
            String topValStr = str(meta, "top_values");
            if (topValStr != null && !topValStr.isBlank()) {
                dto.setTopValues(Arrays.asList(topValStr.split(",\\s*")));
            }
        } catch (Exception e) {
            log.warn("Failed to parse column metadata: column={}, error={}", columnName, e.getMessage());
        }
        return dto;
    }

    private String str(Map<String, Object> map, String key) {
        Object val = map.get(key);
        return val != null ? val.toString() : null;
    }

    // ─── Result type ──────────────────────────────────────────────────────────

    public enum UpdateResult {
        ACCEPTED, NO_CHANGE, NOT_FOUND, CONFLICT, BAD_REQUEST
    }
}
