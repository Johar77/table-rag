package com.tablerag.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.tablerag.model.po.FilePO;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * MyBatis-Plus mapper for the {@code files} table.
 * All standard CRUD operations are inherited from {@link BaseMapper}.
 */
@Mapper
public interface FileMapper extends BaseMapper<FilePO> {

    /**
     * Selects a file record by fileId regardless of its logical-delete status.
     * Used in {@code FileStorageService.save()} to detect and restore previously-deleted records,
     * bypassing the {@code @TableLogic} filter that MyBatis-Plus adds automatically.
     *
     * @param fileId business key (16-char hex)
     * @return matching record (active or deleted), or {@code null} if never uploaded
     */
    @Select("SELECT * FROM files WHERE file_id = #{fileId} LIMIT 1")
    FilePO selectByFileIdRaw(@Param("fileId") String fileId);

    /**
     * Finds the active record whose pending_file_id equals the given value.
     * Used during atomic swap to locate the old record from the new fileId.
     */
    @Select("SELECT * FROM files WHERE pending_file_id = #{pendingFileId} AND is_deleted = 0 LIMIT 1")
    FilePO selectActiveByPendingFileId(@Param("pendingFileId") String pendingFileId);

    /**
     * Physically removes a record by primary key, bypassing @TableLogic.
     * Used to clean up stale pending records from failed update attempts.
     */
    @Delete("DELETE FROM files WHERE id = #{id}")
    void deletePendingById(@Param("id") Long id);
}
