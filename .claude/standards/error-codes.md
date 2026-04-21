# 错误码规范

参考：阿里巴巴 Java 开发手册（泰山版）附录 · 错误码

---

## 格式

HTTP 错误响应统一结构：
```json
{
  "error": "人类可读的错误描述（同时适合展示给用户）",
  "code": "错误码"
}
```

---

## 错误码设计规则

- 全大写下划线：`FILE_TYPE_INVALID`
- 格式：`{领域}_{描述}`，描述用动词+名词形式
- 同一错误在不同地方触发，**复用同一错误码**
- 错误码一旦对外发布，**不允许修改**（前端/调用方依赖）
- `error` 字段的文案允许按业务迭代更新，但 `code` 不变

---

## 错误码列表

### 文件相关（FILE_xxx）
| 错误码 | HTTP 状态 | 说明 |
|--------|-----------|------|
| `FILE_EMPTY` | 400 | 上传文件为空 |
| `FILE_TYPE_INVALID` | 400 | 不支持的文件类型（非 xlsx/xls）|
| `FILE_TOO_LARGE` | 400 | 文件超过大小限制 |
| `FILE_PARSE_ERROR` | 500 | Excel 解析失败 |
| `FILE_NOT_FOUND` | 404 | fileId 对应文件不存在 |
| `FILE_SHEET_NOT_FOUND` | 400 | 指定的 sheetIndex 不存在 |

### 查询相关（QUERY_xxx）
| 错误码 | HTTP 状态 | 说明 |
|--------|-----------|------|
| `QUERY_EMPTY` | 400 | 查询内容为空 |
| `QUERY_FILE_NOT_FOUND` | 400 | 指定的 fileId 不存在 |
| `QUERY_TIMEOUT` | 500 | ReAct 循环超时 |
| `QUERY_SQL_REJECTED` | 400 | SQL 不是 SELECT 语句 |
| `QUERY_SQL_ERROR` | 500 | SQL 执行失败 |

### 系统相关（SYS_xxx）
| 错误码 | HTTP 状态 | 说明 |
|--------|-----------|------|
| `SYS_AI_ERROR` | 500 | AI 接口调用失败 |
| `SYS_DB_ERROR` | 500 | 数据库操作失败 |
| `SYS_INTERNAL` | 500 | 未预期的内部错误 |

---

## 使用方式

```java
// Java
return ResponseEntity.badRequest()
    .body(Map.of(
        "error", "Only .xlsx and .xls files are supported",
        "code", "FILE_TYPE_INVALID"
    ));
```

```typescript
// TypeScript 前端
if (data.code === 'FILE_TYPE_INVALID') {
  errorMsg.value = '仅支持 .xlsx 和 .xls 格式'
}
```

---

## 规则

- **不允许**直接把 `e.getMessage()` 作为 `error` 字段返回（可能含内部路径/SQL）
- `SYS_INTERNAL` 对应的 `error` 文案统一为 `"An internal error occurred"`，详情只记日志
- 前端收到 4xx 错误，**展示** `error` 字段文案；收到 5xx，显示通用"服务异常，请稍后重试"
