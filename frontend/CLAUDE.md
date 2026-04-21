# Frontend Coding Standards

Vue 3 + TypeScript + Vite. These rules are checked by `/code-check` after every change.

## Lint Commands

```bash
# Auto-fix style issues (ESLint + Prettier)
npm run lint      # ESLint fix
npm run format    # Prettier format

# Check only (no auto-fix, for CI)
npm run lint:check
npm run format:check
```

## High-priority rules (always apply)

**fetch responses**
- Never `await res.json()` directly — the server may return HTML or an empty body on error
- Pattern:
  ```ts
  const text = await res.text()
  let data: any
  try { data = JSON.parse(text) }
  catch { throw new Error(`Server error (${res.status}): ${text.slice(0, 200)}`) }
  ```

**SSE / streaming fetch**
- Must include an `AbortController` + `setTimeout` timeout
- User must get an error message on hang, not a silent spinner

**File upload validation**
- Check both extension (`file.name`) AND MIME type (`file.type`)
- Valid MIME: `application/vnd.openxmlformats-officedocument.spreadsheetml.sheet` or `application/vnd.ms-excel`

## Domain standards (read when relevant)

| Topic | File |
|-------|------|
| API 接口规范 | `.claude/standards/api.md` |
| 日志规范 | `.claude/standards/logging.md` |
| 安全规范 | `.claude/standards/security.md` |
| 错误码规范 | `.claude/standards/error-codes.md` |
