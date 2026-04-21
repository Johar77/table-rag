# 安全规范

参考：阿里巴巴 Java 开发手册（泰山版）第六章 · 安全规约、OWASP Top 10

---

## 输入验证

- 所有外部输入必须校验，不信任前端传来的任何值
- 文件上传：同时校验扩展名 + MIME type，拒绝非 xlsx/xls
- 路径参数：fileId 只允许 hex 字符（`[0-9a-f]{16}`），防路径穿越
- 查询内容：限制长度（最大 2000 字符），防超长 prompt 注入
- SQL：只允许 SELECT（SqlExecutor 已强制），不得通过任何方式绕过

---

## 信息泄露防护

HTTP 错误响应**禁止**包含：
- 异常堆栈信息
- 内部文件路径
- SQL 语句内容
- `e.getMessage()` 原文

正确处理：`log.error("context", e)` + 返回 `{"error": "Processing failed", "code": "SYS_INTERNAL"}`

---

## 文件安全

- 上传文件存储名：`{fileId}_{UUID8}.xlsx`，不用原始文件名（防路径穿越 + 名称冲突）
- 上传目录与代码目录分离，不放在 `static/` 可直接访问的路径
- 不提供直接下载原始文件的接口（本项目无此需求）
- 文件大小限制：50MB（application.properties 已配置）

---

## CORS 配置

- 开发环境：`allowedOriginPatterns("http://localhost:*")`
- 生产环境：限定具体域名，不用 `"*"`
- 不将 `allowCredentials(true)` 与通配符 origin 同时使用

---

## 依赖安全

- 定期运行 `mvn dependency-check:check` 和 `npm audit`
- sqlite-vec 扩展只从官方 GitHub Releases 下载，校验文件大小
- 不在代码中硬编码 API Key，统一通过环境变量注入

---

## SQL 安全

- 动态表名（`data_{fileId}`）通过白名单验证（fileId 只含 hex 字符）
- 禁止直接拼接用户输入到 SQL
- LLM 生成的 SQL 只允许 SELECT，通过前缀检查强制执行

---

## 生产部署（供参考）

- HTTPS 强制：所有接口走 HTTPS
- API Key 通过环境变量注入，不写入 `application.properties`
- 日志文件设置访问权限，不可被 web 访问
