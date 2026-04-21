package com.tablerag.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tablerag.answering.ReactAgent;
import com.tablerag.ingestion.FileStorageService;
import com.tablerag.model.po.FilePO;
import com.tablerag.retrieval.TableRetriever;
import io.micrometer.context.ContextSnapshot;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Slf4j
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class QueryController {

    private final TableRetriever tableRetriever;
    private final ReactAgent reactAgent;
    private final ObjectMapper objectMapper;
    private final FileStorageService fileStorageService;

    private final ExecutorService executor = Executors.newFixedThreadPool(10);

    @PreDestroy
    public void shutdown() {
        executor.shutdown();
    }

    /**
     * POST /api/query
     * Accepts a question and fileId, returns an SSE stream with:
     *   - event: "step"   — each ReAct iteration (thought + SQL + observation)
     *   - event: "answer" — the final answer
     *   - event: "error"  — on failure
     *
     * Request body (JSON):
     * {
     *   "fileId": "...",
     *   "query":  "..."
     * }
     */
    @PostMapping(value = "/query", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter query(@RequestBody Map<String, String> body) {
        String fileId = body.get("fileId");
        String query = body.get("query");

        SseEmitter emitter = new SseEmitter(120_000L); // 2 min timeout

        if (fileId == null || fileId.isBlank() || query == null || query.isBlank()) {
            submitWithTrace(() -> {
                try {
                    emitter.send(SseEmitter.event()
                            .name("error")
                            .data(objectMapper.writeValueAsString(
                                    Map.of("message", "fileId and query are required"))));
                    emitter.complete();
                } catch (Exception e) {
                    emitter.completeWithError(e);
                }
            });
            return emitter;
        }

        submitWithTrace(() -> {
            try {
                log.info("Query started: fileId={}, queryLength={}", fileId, query.length());

                // Resolve the active versioned data table for this fileId
                FilePO fileRecord = fileStorageService.findByFileId(fileId);
                if (fileRecord == null) {
                    emitter.send(SseEmitter.event()
                            .name("error")
                            .data(objectMapper.writeValueAsString(
                                    Map.of("message", "File not found"))));
                    emitter.complete();
                    return;
                }
                int version = fileRecord.getCurrentVersion() != null ? fileRecord.getCurrentVersion() : 1;
                String tableName = "data_" + fileId + "_" + version;

                // Retrieve context (vector key is always the stable fileId)
                TableRetriever.RetrievalResult retrieved = tableRetriever.retrieve(query, fileId);

                // Run ReAct agent with SSE step callbacks
                ReactAgent.AgentResult result = reactAgent.run(
                        query,
                        retrieved.schemaHits(),
                        retrieved.cellHits(),
                        tableName,
                        step -> {
                            try {
                                emitter.send(SseEmitter.event()
                                        .name("step")
                                        .data(objectMapper.writeValueAsString(Map.of(
                                                "thoughtAction", step.thoughtAction(),
                                                "observation", step.observation()
                                        ))));
                            } catch (Exception e) {
                                log.warn("Failed to send step event: {}", e.getMessage());
                            }
                        }
                );

                // Send final answer
                emitter.send(SseEmitter.event()
                        .name("answer")
                        .data(objectMapper.writeValueAsString(Map.of(
                                "answer", result.answer(),
                                "stepCount", result.steps().size(),
                                "success", result.success()
                        ))));

                emitter.complete();
                log.info("Query complete: fileId={}, steps={}", fileId, result.steps().size());

            } catch (Exception e) {
                log.error("Query failed: fileId={}", fileId, e);
                try {
                    emitter.send(SseEmitter.event()
                            .name("error")
                            .data(objectMapper.writeValueAsString(
                                    Map.of("message", "Query processing failed"))));
                    emitter.complete();
                } catch (Exception ex) {
                    emitter.completeWithError(ex);
                }
            }
        });

        return emitter;
    }

    /**
     * Submits a task to the executor while propagating the current Micrometer tracing context
     * (traceId, spanId, and any other thread-local state captured by ContextSnapshot).
     * Standard Java thread pools do not inherit parent context automatically;
     * ContextSnapshot.captureAll() snapshots all registered propagators at call-site
     * and restores them inside the task thread.
     */
    private void submitWithTrace(Runnable task) {
        ContextSnapshot snapshot = ContextSnapshot.captureAll();
        executor.submit(() -> {
            try (ContextSnapshot.Scope ignored = snapshot.setThreadLocals()) {
                task.run();
            }
        });
    }
}
