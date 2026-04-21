# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

TableRAG — a local RAG system for querying Excel files via natural language. Based on the TableRAG paper (arxiv 2410.04739).

## Architecture

Two-module project:
- `backend/` — Spring Boot 3.3 + Java 17 REST API
- `frontend/` — Vue 3 + Vite SPA

### Backend Package Structure (`com.tablerag`)
- `config/` — AppProperties, AiConfig (VectorStore selection), DatabaseConfig (SQLite init), CorsConfig, MybatisPlusMetaHandler
- `model/po/` — BasePO (id, createBy, updateBy, createTime, updateTime, isDeleted), FilePO
- `model/dto/` — FileListItemDTO, FileDetailDTO, ColumnInfoDTO
- `model/` — ColumnProfile (kind: NUMERIC/DATETIME/CATEGORICAL/TEXT), ParsedTable
- `mapper/` — FileMapper (MyBatis-Plus BaseMapper)
- `service/` — FileService (file CRUD), IngestionService (orchestrates upload pipeline)
- `ingestion/` — ExcelParser (EasyExcel), FileStorageService (unique filename), SqliteLoader, SchemaIndexer, CellIndexer
- `retrieval/` — VectorStore interface, SqliteVecStore (preferred), InMemoryVectorStore (fallback), QueryExpander, TableRetriever
- `answering/` — SqlExecutor (SELECT-only, 10s timeout), ReactAgent (ReAct loop)
- `web/` — UploadController (POST /api/upload), FileController (GET /api/files), QueryController (POST /api/query SSE)
- `web/filter/` — request filters (logging, CORS)

### Storage
- Single SQLite file `./data/tablerag.db`
- `files` table: file metadata with BasePO fields
- `data_{fileId}` dynamic tables: Excel row data (all columns as TEXT)
- `schema_vec` / `cell_vec`: sqlite-vec virtual tables (vec0) for KNN search
- `schema_vectors_fallback` / `cell_vectors_fallback`: BLOB-based fallback tables (always populated)

详细 Schema 见 `.claude/standards/schema.md`

### Vector Search
- Preferred: sqlite-vec extension (`./lib/vec0.dll`) — SQL KNN queries
- Fallback: Java cosine similarity on BLOB embeddings loaded into memory
- Selection happens at startup in `AiConfig.vectorStore()` bean

### Key Data Flow
1. Upload → FileStorageService (unique name: `{fileId}_{UUID8}.xlsx`) → ExcelParser → SqliteLoader + SchemaIndexer + CellIndexer
2. Query → QueryExpander (LLM JSON) → TableRetriever (embed + KNN) → ReactAgent (ReAct loop with SQL) → SSE stream

## Commands

### Backend

Maven must bypass the aliyun wildcard mirror — always pass both settings files:

```bash
cd backend

# Compile check
JAVA_HOME="/d/Program Files/Java/jdk-17" MAVEN_OPTS="-Dfile.encoding=UTF-8" \
  mvn compile -gs settings-global.xml -s settings-project.xml

# Build JAR
JAVA_HOME="/d/Program Files/Java/jdk-17" MAVEN_OPTS="-Dfile.encoding=UTF-8" \
  mvn package -DskipTests -gs settings-global.xml -s settings-project.xml

# Run JAR (DashScope/Qwen is the default provider)
DASHSCOPE_API_KEY=sk-xxx "/d/Program Files/Java/jdk-17/bin/java" \
  -jar target/table-rag-backend-0.0.1-SNAPSHOT.jar

# Run single test
JAVA_HOME="/d/Program Files/Java/jdk-17" MAVEN_OPTS="-Dfile.encoding=UTF-8" \
  mvn test -Dtest=ExcelParserTest -gs settings-global.xml -s settings-project.xml
```

JDK 17 is at `D:\Program Files\Java\jdk-17`. The `-gs settings-global.xml` overrides the global settings to remove the `mirrorOf: *` aliyun mirror that blocks Spring AI milestone repos.

### Frontend
```bash
cd frontend

npm install
npm run dev        # http://localhost:5173 (proxies /api to :8088)
npm run build      # output to dist/
```

### Lint
```bash
# Backend (from backend/)
cd backend
JAVA_HOME="/d/Program Files/Java/jdk-17" MAVEN_OPTS="-Dfile.encoding=UTF-8" \
  mvn checkstyle:check -gs settings-global.xml -s settings-project.xml    # style only
JAVA_HOME="/d/Program Files/Java/jdk-17" MAVEN_OPTS="-Dfile.encoding=UTF-8" \
  mvn verify -DskipTests -gs settings-global.xml -s settings-project.xml  # style + bugs

# Frontend (from frontend/)
cd frontend
npm run lint          # ESLint auto-fix
npm run format        # Prettier format
npm run lint:check    # check only (no auto-fix)
npm run format:check
```

### Production (single JAR)
```bash
cd frontend && npm run build
cp -r dist/* ../backend/src/main/resources/static/
cd ../backend
JAVA_HOME="/d/Program Files/Java/jdk-17" MAVEN_OPTS="-Dfile.encoding=UTF-8" \
  mvn package -DskipTests -gs settings-global.xml -s settings-project.xml
DASHSCOPE_API_KEY=sk-xxx "/d/Program Files/Java/jdk-17/bin/java" \
  -jar target/table-rag-backend-0.0.1-SNAPSHOT.jar
```

## Configuration

`backend/src/main/resources/application.properties` — key params:
- `tablerag.cell-budget-b` — max distinct cell values per column (default 10000)
- `tablerag.retrieval-top-k` — top-K per query (default 5)
- `tablerag.max-react-iterations` — ReAct loop limit (default 6)
- `tablerag.sqlite-vec-path` — path to sqlite-vec native extension (no suffix)

Default provider is **DashScope/Qwen** (`DASHSCOPE_API_KEY`). Switch to OpenAI or Ollama by commenting/uncommenting sections in `application.properties`. MyBatis-Plus is used for the `files` table (soft-delete via `isDeleted`, auto-fill createTime/updateTime via `MybatisPlusMetaHandler`); raw JDBC is used for all dynamic `data_{fileId}` tables.

## sqlite-vec Setup

Download the native extension for your OS from https://github.com/asg017/sqlite-vec/releases and place it at `./lib/vec0.dll` (Windows) / `./lib/vec0.so` (Linux) / `./lib/vec0.dylib` (macOS). If missing, the system automatically falls back to Java cosine similarity.

## Coding Standards

Rules are split by concern — read the relevant file before implementing:

| Scope | File |
|-------|------|
| Java / Spring Boot | `backend/CLAUDE.md` (auto-loaded when editing backend) |
| TypeScript / Vue | `frontend/CLAUDE.md` (auto-loaded when editing frontend) |
| API 接口规范 | `.claude/standards/api.md` |
| 数据库规范 | `.claude/standards/database.md` |
| Schema 表结构参考 | `.claude/standards/schema.md` |
| 日志规范 | `.claude/standards/logging.md` |
| 安全规范 | `.claude/standards/security.md` |
| 错误码规范 | `.claude/standards/error-codes.md` |
| 缓存规范 | `.claude/standards/caching.md` |
| Java 编码规范 | `.claude/standards/java.md` |
| TypeScript 编码规范 | `.claude/standards/typescript.md` |
| Vue 3 编码规范 | `.claude/standards/vue.md` |
| React 编码规范 | `.claude/standards/react.md` |
| Python 编码规范 | `.claude/standards/python.md` |

After every code change, run `/code-check` on modified files before telling the user the task is done.

## Key Design Decisions

- All Excel column values stored as TEXT in SQLite; numeric comparisons need `CAST("col" AS REAL)`
- All column names wrapped in double quotes in DDL and SQL to handle reserved words and spaces
- Default embeddings use Qwen `text-embedding-v2` (1536 dims); change model in `application.properties`
- ReAct prompt instructs LLM to use the same language as the user's question
- SSE stream: `event: step` per ReAct iteration, `event: answer` for final result
