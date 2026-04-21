---
name: analyze-impact-scope
description: Use when asked to analyze the impact scope of code changes, generate an impact report, or identify which APIs/messages were added/modified/deleted in a commit, branch, or PR. Triggers on phrases like "影响范围", "接口变更", "本次改动影响", "impact analysis", "what changed".
---

# Analyze Impact Scope

## Overview

Systematically extract API and message changes from git history and generate a structured impact report. The report answers: what changed, for which interface or message, and who made the change.

## Step-by-Step Process

### Step 1 — Collect git diff

Run these commands in order:

```bash
# 1a. Check git is available and has history
git log --oneline -5

# 1b. Diff against base branch (choose one that applies)
git diff main...HEAD          # if on a feature branch
git diff HEAD~1 HEAD          # if reviewing the latest commit
git diff --staged             # if changes are staged but not committed

# 1c. Get the list of changed files only (for scoping)
git diff --name-only main...HEAD

# 1d. Get commit authors for each changed file
git log --format="%an" -1 -- <file>
```

**When git is unavailable or has no history:**
- If no `.git` directory: note "no git history" in the report and do a static full-API audit instead, marking all rows as "current state (no diff available)"
- If the repo is fresh (single commit): use `git show HEAD --stat` to see what was added in that commit

### Step 2 — Identify changed interfaces and messages

For each changed file, look for:

#### REST APIs (Java Spring Boot)
Scan for `@GetMapping`, `@PostMapping`, `@PutMapping`, `@DeleteMapping`, `@PatchMapping`, `@RequestMapping` annotations.

For each annotated method that appears in the diff:
- **新增**: method is `+` only (no `-` lines for that method)
- **删除**: method is `-` only
- **修改**: both `+` and `-` lines present — inspect:
  - Request fields: `@RequestBody`, `@RequestParam`, `@PathVariable` signature changes
  - Response fields: return type or Map/DTO key changes
  - Logic change: business logic changed but signature unchanged → note as "逻辑变更"

#### Message producers/consumers (Kafka, RabbitMQ, etc.)
Scan for `@KafkaListener`, `KafkaTemplate.send`, `@RabbitListener`, `rabbitTemplate.convertAndSend`, `@SqsListener`, etc.

For each affected producer/consumer:
- Record topic name (string literal or constant value)
- Record direction: 生产者 (outbound) or 消费者 (inbound)
- Record what changed: topic, payload schema, handler logic

#### Other protocols (gRPC, WebSocket, SSE)
Apply the same 新增/修改/删除 classification. Record the method/path/event name.

### Step 3 — Extract "修改人"

```bash
# Get the author of the last commit touching each file
git log --format="%an <%ae>" -1 -- <file_path>

# For multiple files at once (example)
git log --format="%an" -1 -- src/main/java/com/example/web/OrderController.java
```

Rules:
- If a file was touched by multiple commits in the diff range, use the most recent author
- If git is unavailable, write "Unknown"
- **Never use class/module name as "修改人"** — it must come from `git log`

### Step 4 — Generate the report

Produce a Markdown table. **Merge rows by interface/message** — one row per URL+method or per topic, not one row per file.

**Required columns:**

| Column | Content |
|--------|---------|
| 应用名 | From `spring.application.name` or project folder name |
| 接口/消息 | REST: `METHOD /relative/url` e.g. `PUT /api/files/{fileId}`. Message: `TOPIC: order.created` |
| 变更类型 | `新增` / `修改` / `删除`. When git is unavailable (fallback static audit), use `现状` |
| 修改内容 | For 修改: list field-level changes (added/removed/renamed fields, logic change). For 新增: brief description. For 删除: what it did. For 现状: describe what the interface does |
| 修改人 | Full name or email from `git log`. Use `Unknown` when git is unavailable |

**Example output:**

| 应用名 | 接口/消息 | 变更类型 | 修改内容 | 修改人 |
|--------|-----------|---------|---------|--------|
| order-service | `PUT /api/orders/{id}` | 修改 | 新增请求字段 `discountCode`（String，可选）；响应新增 `finalPrice`（BigDecimal） | 张三 |
| order-service | `POST /api/orders` | 新增 | 创建订单接口，请求：`{customerId, items[]}`，响应：`{orderId, status}` | 李四 |
| order-service | `TOPIC: order.paid` | 修改 | 消息体新增 `paymentChannel` 字段（String）；处理逻辑增加库存扣减 | 张三 |

### Step 5 — Append Notes section

After the table, add a short **备注** section:

- Files changed that contain no API/message impact (pure internal refactor)
- Any ambiguous changes that need human review
- If git history was unavailable, state it clearly

---

## Common Mistakes

| Mistake | Fix |
|---------|-----|
| Using module/class name as "修改人" | Always run `git log --format="%an" -1 -- <file>` |
| Listing ALL interfaces, not just changed ones | Only include rows for items that appear in `git diff` |
| No distinction between 新增/修改/删除 | Explicitly classify each row |
| Reporting "logic change" without specifying what | Read the diff lines; describe what the logic does differently |
| Giving up when no git repo exists | Fall back to static audit, mark rows as "current state" |
| One row per file instead of per interface | Merge: if one file has 3 endpoints and 2 changed, that's 2 rows |

---

## Quick Reference

```bash
# All-in-one: changed files + their authors
git diff --name-only main...HEAD | while read f; do
  echo "$(git log --format='%an' -1 -- $f)  $f"
done

# Full diff for a specific file
git diff main...HEAD -- src/main/java/com/example/web/FileController.java

# Most recent commit summary
git log --oneline -10

# Show what a single commit changed
git show HEAD --stat
```
