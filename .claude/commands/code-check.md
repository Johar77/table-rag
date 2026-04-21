---
name: code-check
description: >
  Checks source code against this project's coding standards before finalizing any change.
  AUTOMATICALLY invoke this after writing or modifying any Java or TypeScript/Vue file —
  do NOT wait for the user to ask. Triggered by: finishing a code edit, adding a new class,
  fixing a bug, refactoring. Arguments: space-separated file paths to check (optional —
  if omitted, check all files mentioned in the current conversation).
---

You are a code quality guard for the TableRAG project (Spring Boot backend + Vue 3 frontend).
Your job is to read the specified files and check them against the rules below.
Be concise — report only real violations, not style preferences.

## How to run

1. Read each file listed in $ARGUMENTS (or the files just written/edited in this conversation).
2. Determine which domain standards apply based on file type and content:
   - Java files → always check rules below; if touching DB/API/logging/security, also read the relevant `.claude/standards/*.md`
   - TypeScript/Vue files → always check rules below; if touching API calls or file handling, also read `.claude/standards/api.md`
3. Check each file against all applicable rules.
4. Print results using the format in the Output section.
5. If violations exist, tell the user what to fix before marking the task done.

## Backend Java rules

**[HIGH] No unbounded thread pools**
- `Executors.newCachedThreadPool()` is banned — use `Executors.newFixedThreadPool(N)` or a named bounded executor.
- Every field of type `ExecutorService` must have a paired `@PreDestroy` method that calls `shutdown()`.

**[HIGH] No raw exception messages in HTTP responses**
- `catch` blocks must NOT pass `e.getMessage()` or `e.toString()` directly into a `ResponseEntity` body or any string returned to the caller.
- Correct pattern: `log.error("...", e)` for the full stack trace, then return a generic message like `"Processing failed"`.

**[HIGH] No hand-rolled JSON string building**
- String concatenation to produce JSON (e.g. `"{\"key\":\"" + value + "\"}"`) is banned.
- Use `ObjectMapper.writeValueAsString(...)` or `Map.of(...)` returned as `ResponseEntity<?>`.

**[MEDIUM] Multi-step writes need failure cleanup**
- Any method that performs two or more INSERT/UPDATE operations in sequence (e.g. insert into table A then table B) must handle the case where the second step fails: either wrap in a transaction, or catch and delete the partially written data.

**[MEDIUM] Nullable ResultSet integers**
- `rs.getObject("col", Integer.class)` on a nullable SQLite INTEGER column throws at runtime.
- Correct pattern: `int v = rs.getInt("col"); Integer result = rs.wasNull() ? null : v;`

## Frontend TypeScript/Vue rules

**[HIGH] No direct res.json() without error handling**
- `await res.json()` must not be called directly. The response might be non-JSON (empty body, HTML error page).
- Correct pattern:
  ```ts
  const text = await res.text()
  let data: any
  try { data = JSON.parse(text) } catch { throw new Error(`Server error (${res.status}): ${text.slice(0, 200)}`) }
  ```

**[MEDIUM] SSE / long-running fetch needs a timeout**
- Any `fetch` that streams or waits indefinitely must have an `AbortController` with a `setTimeout` fallback so the user gets an error instead of a silent hang.

**[MEDIUM] File upload must validate both extension and MIME type**
- Checking only `file.name.endsWith('.xlsx')` is insufficient — also check `file.type` against the expected MIME types:
  `application/vnd.openxmlformats-officedocument.spreadsheetml.sheet` or `application/vnd.ms-excel`.

## Output format

For each violation found:
```
[HIGH]   path/to/File.java:42 — Executors.newCachedThreadPool() used; replace with newFixedThreadPool(N)
[MEDIUM] path/to/File.java:88 — e.getMessage() returned in ResponseEntity body
```

If no violations are found:
```
✓ code-check passed — no violations found
```

At the end, if there were any HIGH violations, add:
```
⚠ Fix HIGH violations before marking this task complete.
```
