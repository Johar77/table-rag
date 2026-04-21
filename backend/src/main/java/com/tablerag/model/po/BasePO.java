package com.tablerag.model.po;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public abstract class BasePO {

    /** Auto-increment primary key */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** Creator identifier */
    @TableField(fill = FieldFill.INSERT)
    private String createBy;

    /** Last updater identifier */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private String updateBy;

    /** Creation timestamp — auto-filled on insert by MetaObjectHandler */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    /** Last update timestamp — auto-filled on insert and update by MetaObjectHandler */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    /** Logical deletion flag: 0 = active, 1 = deleted. Filtered automatically by MyBatis-Plus. */
    @TableLogic
    private Integer isDeleted;
}
