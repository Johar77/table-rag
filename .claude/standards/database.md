# 数据库规范

参考：阿里巴巴 Java 开发手册（泰山版）第四章 · MySQL 数据库

---

## 建表规范

- 表名、列名全小写，单词用下划线：`file_id`，不用驼峰
- 所有表必须有 BasePO 字段：`id, create_by, update_by, create_time, update_time, is_deleted`
- 必须有主键，推荐自增 INTEGER（SQLite AUTOINCREMENT）
- 逻辑删除：`is_deleted = 1`，查询时带 `AND is_deleted = 0`
- 动态数据表命名：`data_{fileId}`
- BasePO 字段（id、create_by、update_by、create_time、update_time、is_deleted）**仅适用于静态表**（`files`、`*_fallback`）；`data_{fileId}` 动态表和 vec0 虚拟表不包含 BasePO 字段

---

## 字段规范

- 字符串字段必须指定长度上限（SQLite TEXT 无强制但要在注释中说明预期）
- 金额/计数类字段不用浮点：存整数 + 单位（如分），避免精度丢失
- 时间字段存 TEXT（ISO 8601 格式）或 INTEGER（Unix 时间戳），统一选一种
- 本项目统一：`TEXT DEFAULT (datetime('now'))`
- NULL 值规范：明确不可空的字段加 `NOT NULL DEFAULT ''` 或合理默认值

---

## SQLite 特殊规则（本项目）

- 所有 Excel 列值存为 TEXT；数值比较必须 `CAST("col" AS REAL)`
- 列名全部用**双引号**包裹：`"column name"`（处理保留字和空格）
- Nullable INTEGER 列读取：`rs.getInt()` + `rs.wasNull()`，禁用 `rs.getObject(col, Integer.class)`
- 连接池 `maximum-pool-size=1`（SQLite 单写限制）
- 启用 WAL 模式提升并发读性能：`PRAGMA journal_mode=WAL`

---

## 索引规范

- `file_id` 外键列必须建索引：
  ```sql
  CREATE INDEX IF NOT EXISTS idx_{table}_{col} ON {table}({col})
  ```
- 命名规范：`idx_表名_字段名`（单字段）、`idx_表名_字段1_字段2`（联合）
- 唯一索引：`uk_表名_字段名`
- vec0 虚拟表 KNN 查询用 `MATCH` 语法（sqlite-vec v0.1.x），禁用旧版 `knn_search/knn_param`

---

## 查询规范

- 只允许 SELECT（SqlExecutor 已强制），不允许 DDL/DML
- 查询超时设为 10 秒
- 结果最多返回 50 行（防 prompt 过长）
- SELECT 指定字段名，不用 `SELECT *`
- WHERE 条件字段必须有索引（避免全表扫描）
- 避免在 WHERE 中对列做函数操作：
  - ✗ `WHERE UPPER(name) = 'ABC'`（索引失效）
  - ✓ 存储时统一大小写

---

## 多步写操作

- 多个 INSERT/UPDATE 必须考虑部分失败：优先用事务，否则捕获异常后清理已写入数据
- 幂等设计：重复执行不产生脏数据（先 DELETE WHERE file_id=? 再 INSERT）
- 批量写用 `batchUpdate()`，不在循环中单条执行（每 500 条一批）

---

## 注释规范

- 每张表必须有注释说明用途
- 含义不自明的字段必须加注释：`is_deleted INTEGER DEFAULT 0 -- 0:正常 1:已删除`
