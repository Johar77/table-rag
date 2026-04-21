# Backend Coding Standards

Spring Boot 3.3 + Java 17. These rules are checked by `/code-check` after every change.

## Lint Commands

```bash
# Style check (Checkstyle)
JAVA_HOME="/d/Program Files/Java/jdk-17" mvn checkstyle:check -gs settings-global.xml -s settings-project.xml

# Bug detection (SpotBugs) — runs during verify phase
JAVA_HOME="/d/Program Files/Java/jdk-17" mvn spotbugs:check -gs settings-global.xml -s settings-project.xml

# Both at once (full verify)
JAVA_HOME="/d/Program Files/Java/jdk-17" MAVEN_OPTS="-Dfile.encoding=UTF-8" \
  mvn verify -DskipTests -gs settings-global.xml -s settings-project.xml
```

> Note: Checkstyle runs automatically on `mvn compile`. To skip during development:
> `mvn compile -Dcheckstyle.skip=true`

## High-priority rules (always apply)

**Thread pools**
- Never `Executors.newCachedThreadPool()` — use `newFixedThreadPool(N)`
- Every `ExecutorService` field needs a paired `@PreDestroy shutdown()`

**Error responses**
- Never return `e.getMessage()` in HTTP response bodies
- Pattern: `log.error("context", e)` → return generic `"Processing failed"`

**JSON serialization**
- Never build JSON by string concatenation
- Use `Map.of(...)` as `ResponseEntity<?>` body, or `ObjectMapper.writeValueAsString(...)`

**Multi-step writes**
- Two or more INSERT/UPDATE in sequence → handle partial failure (transaction or compensating delete)

**Nullable ResultSet integers**
- `rs.getObject("col", Integer.class)` crashes on SQLite nullable columns
- Use: `int v = rs.getInt("col"); Integer r = rs.wasNull() ? null : v;`

## Domain standards (read when relevant)

| Topic | File |
|-------|------|
| API 接口规范 | `.claude/standards/api.md` |
| 数据库规范 | `.claude/standards/database.md` |
| 日志规范 | `.claude/standards/logging.md` |
| 安全规范 | `.claude/standards/security.md` |
| 错误码规范 | `.claude/standards/error-codes.md` |
| 缓存规范 | `.claude/standards/caching.md` |

Read the relevant standard file before implementing features in that domain.
