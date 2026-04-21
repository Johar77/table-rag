# 日志规范

## 级别使用

| 级别    | 场景                                      |
| ----- | --------------------------------------- |
| ERROR | 需要人工介入的故障（含完整堆栈）                        |
| WARN  | 可自动恢复的异常（如 sqlite-vec 加载失败，fallback 生效） |
| INFO  | 关键业务节点（文件上传完成、索引完成、查询开始）                |
| DEBUG | 开发调试信息（批量写入数量、向量搜索命中数）                  |

## 内容规范

- 必须包含关键上下文，如 `fileId`、`rowCount`
  - 好：`log.info("Indexing complete: fileId={}, rows={}", fileId, rows)`
  - 差：`log.info("done")`
- 不能记录用户输入的完整内容（查询文本可能含敏感业务数据）
  - 好：`log.info("Query received: fileId={}, queryLength={}", fileId, query.length())`
  - 差：`log.info("Query: {}", query)`
- 异常必须传入 log 方法（不要只记 message）
  - 好：`log.error("Upload failed for file {}", originalName, e)`
  - 差：`log.error("Upload failed: {}", e.getMessage())`
- 

## 格式

- 使用 Slf4j + `{}` 占位符，不用字符串拼接
- 生产环境 INFO 级别，开发环境 DEBUG

---

## 链路追踪（TraceId / SpanId）

### 方案：Micrometer Tracing（Spring Boot 3.x 官方推荐）

本项目使用 **Micrometer Tracing + Brave bridge**，无需手写 Filter。
Spring Boot 自动为每个 HTTP 请求创建 Span 并将 `traceId` / `spanId` 注入 MDC。

### 依赖配置

```xml
<!-- pom.xml -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-actuator</artifactId>
</dependency>
<dependency>
  <groupId>io.micrometer</groupId>
  <artifactId>micrometer-tracing-bridge-brave</artifactId>
</dependency>
```

```properties
# application.properties
# 开发环境采样 100%；生产建议 0.1（10%）
management.tracing.sampling.probability=1.0
```

### logback-spring.xml 日志格式

```xml
<pattern>%d{yyyy-MM-dd HH:mm:ss.SSS} %-5level [%thread] %logger{50}
    [traceId:%X{traceId},spanId:%X{spanId}] %msg%n</pattern>
```

Brave bridge 自动向 MDC 写入 `traceId` 和 `spanId`，无需额外代码。

### 异步线程传递（ContextSnapshot）

Micrometer Tracing 上下文不自动跨线程传递。自定义 `ExecutorService` 提交任务时
必须用 `ContextSnapshot` 捕获并还原上下文：

```java
// ✓ 正确：提交任务时捕获当前 Micrometer 上下文（含 traceId/spanId）
private void submitWithTrace(Runnable task) {
    ContextSnapshot snapshot = ContextSnapshot.captureAll();
    executor.submit(() -> {
        try (ContextSnapshot.Scope ignored = snapshot.setThreadLocals()) {
            task.run();
        }
    });
}

// ✗ 禁止：手动复制 MDC（仅传递字符串，无法传递 Brave TraceContext）
// Map<String, String> ctx = MDC.getCopyOfContextMap();
```

`ContextSnapshot.captureAll()` 来自 `io.micrometer:context-propagation`，
随 `micrometer-tracing-bridge-brave` 传递依赖自动引入。

### 对接外部 APM（可选）

| 方案 | 额外依赖 | 说明 |
|------|---------|------|
| Zipkin | `zipkin-reporter-brave` | 推送 Span 到 Zipkin Server |
| Prometheus + Grafana Tempo | `micrometer-tracing-bridge-otel` + OTEL exporter | 换 bridge 即可切换 |
| SkyWalking | SkyWalking Java Agent（无需代码改动） | Agent 自动接管 Micrometer |

### 规则检查点

| 检查项 | 要求 |
|--------|------|
| 依赖 | `spring-boot-starter-actuator` + `micrometer-tracing-bridge-brave` |
| 采样率 | `management.tracing.sampling.probability=1.0`（dev），`0.1`（prod） |
| 日志格式 | pattern 中必须包含 `%X{traceId}` 和 `%X{spanId}` |
| 异步传递 | 向 ExecutorService 提交任务时用 `ContextSnapshot.captureAll()` |
| 禁止 | 禁止手动 `MDC.put("traceId", ...)` 或自定义 TraceId Filter |
