# API 接口规范

参考：阿里巴巴 Java 开发手册（泰山版）第五章 · 服务规约、RESTful API 设计最佳实践

---

## URL 设计

- 资源名用**复数名词**：`/api/files`，不用 `/api/file` 或 `/api/getFile`
- 层级**不超过两级**：`/api/files/{fileId}/columns`
- 单词用**连字符**：`/api/query-results`，不用下划线或驼峰
- URL 全小写
- 不在 URL 中体现动作（动作由 HTTP 方法表达）：
  - ✗ `/api/deleteFile?id=xxx`
  - ✓ `DELETE /api/files/{fileId}`

## HTTP 方法

| 操作 | 方法 | 幂等 | 示例 |
|------|------|------|------|
| 查询列表 | GET | ✓ | `GET /api/files` |
| 查询单个 | GET | ✓ | `GET /api/files/{id}` |
| 创建 | POST | ✗ | `POST /api/files` |
| 全量更新 | PUT | ✓ | `PUT /api/files/{id}` |
| 部分更新 | PATCH | ✗ | `PATCH /api/files/{id}` |
| 删除 | DELETE | ✓ | `DELETE /api/files/{id}` |
| 流式输出 | POST + SSE | ✗ | `POST /api/query` |

---

## 请求规范

- Content-Type：JSON 用 `application/json`；文件上传用 `multipart/form-data`
- 路径参数用于资源定位：`/api/files/{fileId}`
- 查询参数用于过滤/分页：`/api/files?page=1&size=20&keyword=xxx`
- 请求体字段用 **camelCase**：`{ "fileId": "abc", "sheetIndex": 0 }`

---

## 响应规范

**成功**：直接返回数据，不额外包装 `{ code, data, msg }`
```json
{ "fileId": "abc", "originalName": "test.xlsx", "rowCount": 100 }
```

**错误**：统一结构（参考 error-codes.md）
```json
{ "error": "Only .xlsx and .xls files are supported", "code": "FILE_TYPE_INVALID" }
```

- 时间字段用 **ISO 8601**：`"2024-01-15T10:30:00+08:00"`
- 布尔字段不加 `is` 前缀（JSON 约定）：`"deleted": false`
- 空集合返回 `[]`，不返回 `null`
- 分页响应包含：`{ "items": [...], "total": 100, "page": 1, "size": 20 }`

---

## HTTP 状态码

| 状态码 | 场景 |
|--------|------|
| 200 OK | 成功 |
| 201 Created | 创建成功（POST 后可选）|
| 400 Bad Request | 客户端参数错误 |
| 401 Unauthorized | 未认证 |
| 403 Forbidden | 无权限 |
| 404 Not Found | 资源不存在 |
| 409 Conflict | 资源冲突（如重复创建）|
| 500 Internal Server Error | 服务端错误（不暴露细节）|

---

## SSE 规范（本项目）

```
event: step
data: {"thoughtAction":"...","observation":"..."}

event: answer
data: {"answer":"...","stepCount":3,"success":true}

event: error
data: {"message":"Processing failed"}
```

- 每个事件后必须有空行分隔
- 前端必须处理 `error` 事件并展示用户友好的错误信息
- 连接超时必须有 `AbortController` 保护

---

## 版本管理

- 当前 MVP 无需版本管理
- 如需版本：URL 前缀 `/api/v2/`（不用 Header 版本，难以调试）
