package com.tablerag.ingestion;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.tablerag.config.AppProperties;
import com.tablerag.mapper.FileMapper;
import com.tablerag.model.po.FilePO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.io.FilenameUtils;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class FileStorageService {

    private final AppProperties props;
    private final FileMapper fileMapper;

    /**
     * Saves an uploaded file to disk and persists metadata.
     * If the same content (by hash) is already active, returns the existing record immediately.
     * fileId is the content hash prefix and never changes for a given document after first upload.
     *
     * @param file      uploaded Excel file
     * @param sheetName selected sheet name (placeholder until Excel is parsed)
     * @return FilePO with id, fileId, paths, etc.
     * @throws IOException if disk I/O fails
     */
    public FilePO save(MultipartFile file, String sheetName) throws IOException {
        byte[] bytes = file.getBytes();
        String contentHash = sha256Prefix(bytes);

        // Check including logically-deleted records (bypasses @TableLogic)
        FilePO existing = fileMapper.selectByFileIdRaw(contentHash);
        if (existing != null) {
            if (existing.getIsDeleted() == 0) {
                // Active record with same content — return immediately (idempotent re-upload)
                log.debug("File already stored: fileId={}", contentHash);
                return existing;
            }
            // Deleted record — restore by writing the file again and reactivating the DB row
            return restoreDeleted(existing, file, bytes, sheetName);
        }

        String originalName = file.getOriginalFilename() != null
                ? file.getOriginalFilename() : "upload.xlsx";
        String ext = resolveExt(originalName);

        // Unique stored name: {fileId}_{UUID8}.{ext}
        String uuid8 = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        String storedName = contentHash + "_" + uuid8 + "." + ext;

        Path uploadDir = Path.of(props.getUploadDir());
        Files.createDirectories(uploadDir);
        Path dest = uploadDir.resolve(storedName);
        Files.write(dest, bytes);
        log.debug("Saved file to disk: {}", dest.toAbsolutePath());

        FilePO po = new FilePO();
        po.setFileId(contentHash);
        po.setOriginalName(originalName);
        po.setStoredName(storedName);
        po.setFilePath(dest.toAbsolutePath().toString());
        po.setSheetName(sheetName);
        po.setStatus("ACTIVE");
        po.setCurrentVersion(1);
        po.setContentHash(contentHash);
        po.setIsDeleted(0);
        po.setCreateTime(LocalDateTime.now());
        po.setUpdateTime(LocalDateTime.now());

        fileMapper.insert(po);
        log.debug("File record inserted: fileId={}, id={}", contentHash, po.getId());
        return po;
    }

    /**
     * Saves a new version of an existing document to disk.
     * Does NOT create a new files table row — the existing record retains the same fileId.
     * Called during hot-update before background indexing starts.
     *
     * @param oldRecord   existing active FilePO
     * @param bytes       new file bytes
     * @param newHash     SHA-256 prefix of the new bytes
     * @return absolute path where the new file was written
     */
    public Path saveNewVersion(FilePO oldRecord, byte[] bytes, String newHash) throws IOException {
        String ext = resolveExt(oldRecord.getOriginalName());
        String uuid8 = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        String storedName = oldRecord.getFileId() + "_v" + (oldRecord.getCurrentVersion() + 1)
                + "_" + uuid8 + "." + ext;

        Path uploadDir = Path.of(props.getUploadDir());
        Files.createDirectories(uploadDir);
        Path dest = uploadDir.resolve(storedName);
        Files.write(dest, bytes);
        log.debug("Saved new version to disk: fileId={}, path={}", oldRecord.getFileId(), dest);
        return dest;
    }

    /**
     * Re-uploads a file that was previously deleted.
     * Writes a fresh copy to disk and reactivates the logical-delete record.
     * Row/col counts are reset to null so the ingestion pipeline re-runs.
     */
    private FilePO restoreDeleted(FilePO deleted, MultipartFile file,
            byte[] bytes, String sheetName) throws IOException {
        String fileId = deleted.getFileId();
        String originalName = file.getOriginalFilename() != null
                ? file.getOriginalFilename() : "upload.xlsx";
        String ext = resolveExt(originalName);

        String uuid8 = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        String storedName = fileId + "_" + uuid8 + "." + ext;

        Path uploadDir = Path.of(props.getUploadDir());
        Files.createDirectories(uploadDir);
        Path dest = uploadDir.resolve(storedName);
        Files.write(dest, bytes);

        // Reactivate: clear logical-delete flag, refresh path, reset stats so pipeline re-runs
        fileMapper.update(new LambdaUpdateWrapper<FilePO>()
                .eq(FilePO::getFileId, fileId)
                .set(FilePO::getIsDeleted, 0)
                .set(FilePO::getStoredName, storedName)
                .set(FilePO::getFilePath, dest.toAbsolutePath().toString())
                .set(FilePO::getOriginalName, originalName)
                .set(FilePO::getSheetName, sheetName)
                .set(FilePO::getRowCount, (Integer) null)
                .set(FilePO::getColCount, (Integer) null)
                .set(FilePO::getStatus, "ACTIVE")
                .set(FilePO::getCurrentVersion, 1)
                .set(FilePO::getContentHash, fileId)
                .set(FilePO::getUpdateTime, LocalDateTime.now()));

        deleted.setIsDeleted(0);
        deleted.setStoredName(storedName);
        deleted.setFilePath(dest.toAbsolutePath().toString());
        deleted.setOriginalName(originalName);
        deleted.setSheetName(sheetName);
        deleted.setRowCount(null);
        deleted.setColCount(null);
        deleted.setCurrentVersion(1);
        deleted.setContentHash(fileId);
        log.debug("Restored deleted file record: fileId={}", fileId);
        return deleted;
    }

    /**
     * Updates row and column counts after indexing is complete.
     */
    public void updateStats(String fileId, int rowCount, int colCount) {
        fileMapper.update(new LambdaUpdateWrapper<FilePO>()
                .eq(FilePO::getFileId, fileId)
                .set(FilePO::getRowCount, rowCount)
                .set(FilePO::getColCount, colCount)
                .set(FilePO::getUpdateTime, LocalDateTime.now()));
    }

    /**
     * Looks up a file record by its fileId.
     * Returns {@code null} if not found (logical delete handled by @TableLogic).
     */
    public FilePO findByFileId(String fileId) {
        return fileMapper.selectOne(new LambdaQueryWrapper<FilePO>()
                .eq(FilePO::getFileId, fileId));
    }

    /**
     * Computes the 16-character hex id (first 8 bytes of SHA-256) for the given bytes.
     */
    public String computeFileId(byte[] data) {
        return sha256Prefix(data);
    }

    private String resolveExt(String filename) {
        if (filename == null) {
            return "xlsx";
        }
        String ext = FilenameUtils.getExtension(filename);
        return (ext == null || ext.isBlank()) ? "xlsx" : ext;
    }

    private String sha256Prefix(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(data);
            StringBuilder sb = new StringBuilder(16);
            for (int i = 0; i < 8; i++) {
                sb.append(String.format("%02x", hash[i]));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new RuntimeException("SHA-256 computation failed", e);
        }
    }
}
