package com.tablerag.service;

import com.tablerag.ingestion.CellIndexer;
import com.tablerag.ingestion.ExcelParser;
import com.tablerag.ingestion.FileStorageService;
import com.tablerag.ingestion.SchemaIndexer;
import com.tablerag.ingestion.SqliteLoader;
import com.tablerag.model.ParsedTable;
import com.tablerag.model.po.FilePO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Orchestrates the full ingestion pipeline for an uploaded Excel file:
 * <ol>
 *   <li>Persist file to disk and record metadata</li>
 *   <li>Parse Excel into columnar model</li>
 *   <li>Load raw data into a dynamic SQLite table</li>
 *   <li>Index schema and cell vectors for retrieval</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IngestionService {

    private final FileStorageService fileStorageService;
    private final ExcelParser excelParser;
    private final SqliteLoader sqliteLoader;
    private final SchemaIndexer schemaIndexer;
    private final CellIndexer cellIndexer;

    /**
     * Processes an uploaded Excel file end-to-end.
     * If the same file (by content hash) was already indexed, returns the cached record
     * without re-running the pipeline.
     *
     * @param file       uploaded Excel file
     * @param sheetIndex zero-based sheet index to index
     * @return ingestion result containing file metadata and parsed table
     * @throws IOException if file I/O fails
     */
    public IngestionResult ingest(MultipartFile file, int sheetIndex) throws IOException {
        // 1. Persist to disk (deduplicates by content hash)
        FilePO filePO = fileStorageService.save(file, "Sheet" + (sheetIndex + 1));

        // 2. Return early if already fully indexed
        if (filePO.getId() != null && filePO.getRowCount() != null) {
            log.info("File already indexed, skipping pipeline: fileId={}", filePO.getFileId());
            ParsedTable cached = excelParser.parse(filePO.getFilePath(), sheetIndex);
            return new IngestionResult(filePO, cached);
        }

        // 3. Parse Excel
        ParsedTable table = excelParser.parse(filePO.getFilePath(), sheetIndex);
        filePO.setSheetName(table.getSheetName());

        // 4. Load raw data into SQLite dynamic table (versioned: data_{fileId}_{version})
        int version = filePO.getCurrentVersion() != null ? filePO.getCurrentVersion() : 1;
        String tableName = "data_" + filePO.getFileId() + "_" + version;
        List<String> colNames = table.getColumns().stream()
                .map(c -> c.getName())
                .collect(Collectors.toList());
        sqliteLoader.load(tableName, colNames, table.getRows());

        // 5. Build schema and cell vector indexes
        schemaIndexer.index(filePO.getFileId(), table.getColumns());
        cellIndexer.index(filePO.getFileId(), table.getColumns(), table.getRows());

        // 6. Persist row/col counts
        fileStorageService.updateStats(filePO.getFileId(), table.getRows().size(), table.getColumns().size());
        filePO.setRowCount(table.getRows().size());
        filePO.setColCount(table.getColumns().size());

        log.info("Ingestion complete: fileId={}, rows={}, cols={}",
                filePO.getFileId(), table.getRows().size(), table.getColumns().size());

        return new IngestionResult(filePO, table);
    }

    /**
     * Immutable result returned by {@link #ingest}.
     */
    public record IngestionResult(FilePO filePO, ParsedTable table) {
    }
}
