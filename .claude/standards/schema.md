# Schema 参考

全部表存储于单个 SQLite 文件 `./data/tablerag.db`。所有表通过 `file_id`（TEXT，SHA-256 前 16 位十六进制）与 `files` 表逻辑关联，**无外键约束**。

---

## 表概览

| 表名 | 类型 | 用途 | BasePO 字段 | 创建时机 |
|------|------|------|------------|---------|
| `files` | 静态 | 文件元数据 | ✅ | 启动时 |
| `data_{fileId}` | 动态（每文件一张） | Excel 原始行数据 | ❌ | 上传时 |
| `schema_vec` | vec0 虚拟表 | 列名向量索引（KNN） | ❌ | 启动时（需 sqlite-vec） |
| `cell_vec` | vec0 虚拟表 | 单元格值向量索引（KNN） | ❌ | 启动时（需 sqlite-vec） |
| `schema_vectors_fallback` | 静态 | schema 向量备用（BLOB） | ✅ | 启动时 |
| `cell_vectors_fallback` | 静态 | cell 向量备用（BLOB） | ✅ | 启动时 |

---

## 关联图

```
files
└── file_id (UK)
      │
      ├──(1:1)──► data_{fileId}        列由 Excel 表头决定，全部 TEXT
      │
      ├──(1:N)──► schema_vec           sqlite-vec 可用时写入
      ├──(1:N)──► schema_vectors_fallback  始终写入（备用）
      │
      ├──(1:N)──► cell_vec             sqlite-vec 可用时写入
      └──(1:N)──► cell_vectors_fallback    始终写入（备用）
```

向量双写策略：每次索引都同时写入 vec0 虚拟表和 fallback 实体表；搜索时只用一种（优先 vec0）。

---

## 1. `files` — 文件元数据

**ORM**：`FilePO extends BasePO`，MyBatis-Plus，mapper：`FileMapper`

| 字段 | 类型 | 约束 | 说明 |
|------|------|------|------|
| `id` | INTEGER | PK AUTOINCREMENT | 内部主键 |
| `file_id` | TEXT | NOT NULL UNIQUE | 业务标识，SHA-256 前 16 位十六进制 |
| `original_name` | TEXT | NOT NULL | 用户上传的原始文件名 |
| `stored_name` | TEXT | NOT NULL UNIQUE | 磁盘文件名：`{fileId}_{UUID8}.xlsx` |
| `file_path` | TEXT | NOT NULL | 磁盘绝对路径 |
| `sheet_name` | TEXT | NOT NULL | 已索引的 Sheet 名 |
| `row_count` | INTEGER | NULL | 数据行数（不含表头），索引完成后填充 |
| `col_count` | INTEGER | NULL | 列数，索引完成后填充 |
| `create_by` | TEXT | NULL | MyBatis-Plus 自动填充 |
| `update_by` | TEXT | NULL | MyBatis-Plus 自动填充 |
| `create_time` | TEXT | DEFAULT datetime('now') | 创建时间 |
| `update_time` | TEXT | DEFAULT datetime('now') | 修改时间 |
| `is_deleted` | INTEGER | DEFAULT 0 | 逻辑删除：0=正常，1=已删除 |

---

## 2. `data_{fileId}` — Excel 原始数据

**操作**：`SqliteLoader`（写入）；`SqlExecutor`（查询）

- 列名来自 Excel 表头，全部用**双引号**包裹（处理保留字和空格）
- 所有列均为 `TEXT`；数值比较需 `CAST("col" AS REAL)`
- 无主键，无 BasePO 字段
- 批量插入：每 500 行一个批次（`JdbcTemplate.batchUpdate`）

**DDL 模板**：
```sql
CREATE TABLE "data_{fileId}" (
    "{col1}" TEXT,
    "{col2}" TEXT,
    ...
)
```

---

## 3. `schema_vec` — 列名向量索引（sqlite-vec）

**操作**：`SchemaIndexer`（写入）；`SqliteVecStore`（搜索）

| 字段 | 类型 | 说明 |
|------|------|------|
| `embedding` | float[1536] | 列名文本的嵌入向量 |
| `file_id` | TEXT | 关联 `files.file_id` |
| `column_name` | TEXT | Excel 列名 |
| `kind` | TEXT | 列数据类型：NUMERIC / DATETIME / CATEGORICAL / TEXT |
| `metadata` | TEXT | JSON：dtype、null_count、min_val、max_val、top_values |

**嵌入文本**：列名本身（不含值）

> sqlite-vec 创建 `schema_vec` 时会自动生成 5 张内部影子表：`schema_vec_auxiliary`、`schema_vec_chunks`、`schema_vec_info`、`schema_vec_rowids`、`schema_vec_vector_chunks00`。这些表由 sqlite-vec 维护，不要直接操作。

---

## 4. `cell_vec` — 单元格值向量索引（sqlite-vec）

**操作**：`CellIndexer`（写入）；`SqliteVecStore`（搜索）

| 字段 | 类型 | 说明 |
|------|------|------|
| `embedding` | float[1536] | 单元格文本的嵌入向量 |
| `file_id` | TEXT | 关联 `files.file_id` |
| `column_name` | TEXT | 所属列名 |
| `cell_value` | TEXT | 非空去重后的单元格值 |
| `frequency` | INTEGER | 该值在列中出现的次数 |

**嵌入文本**：`"{columnName}: {cellValue}"`  
**预算限制**：每列最多索引 `cell-budget-b` 个高频值（默认 10000，实际由 `AppProperties` 控制）

> 同理，`cell_vec` 也会生成 5 张内部影子表：`cell_vec_auxiliary`、`cell_vec_chunks`、`cell_vec_info`、`cell_vec_rowids`、`cell_vec_vector_chunks00`。

---

## 5. `schema_vectors_fallback` — schema 向量备用

**操作**：`SchemaIndexer`（写入）；`InMemoryVectorStore`（搜索，Java 余弦相似度）

| 字段 | 类型 | 约束 | 说明 |
|------|------|------|------|
| `id` | INTEGER | PK AUTOINCREMENT | 内部主键 |
| `file_id` | TEXT | NOT NULL | 关联 `files.file_id` |
| `column_name` | TEXT | NOT NULL | Excel 列名 |
| `kind` | TEXT | NOT NULL | 列数据类型 |
| `metadata` | TEXT | NOT NULL | JSON 统计信息 |
| `embedding` | BLOB | NOT NULL | 向量二进制（Little-Endian float[]，1536 维） |
| `create_by/update_by` | TEXT | NULL | MyBatis-Plus 自动填充 |
| `create_time/update_time` | TEXT | DEFAULT | 时间戳 |
| `is_deleted` | INTEGER | DEFAULT 0 | 逻辑删除 |

**索引**：`idx_schema_fb_file ON schema_vectors_fallback(file_id)`

---

## 6. `cell_vectors_fallback` — cell 向量备用

**操作**：`CellIndexer`（写入）；`InMemoryVectorStore`（搜索，Java 余弦相似度）

| 字段 | 类型 | 约束 | 说明 |
|------|------|------|------|
| `id` | INTEGER | PK AUTOINCREMENT | 内部主键 |
| `file_id` | TEXT | NOT NULL | 关联 `files.file_id` |
| `column_name` | TEXT | NOT NULL | 所属列名 |
| `cell_value` | TEXT | NOT NULL | 单元格值 |
| `frequency` | INTEGER | NOT NULL | 出现频次 |
| `embedding` | BLOB | NOT NULL | 向量二进制（Little-Endian float[]，1536 维） |
| `create_by/update_by` | TEXT | NULL | MyBatis-Plus 自动填充 |
| `create_time/update_time` | TEXT | DEFAULT | 时间戳 |
| `is_deleted` | INTEGER | DEFAULT 0 | 逻辑删除 |

**索引**：`idx_cell_fb_file ON cell_vectors_fallback(file_id)`
