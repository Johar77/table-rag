package com.tablerag.answering;

import com.tablerag.config.AppProperties;
import com.tablerag.retrieval.VectorStore.SearchHit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Component
@RequiredArgsConstructor
public class ReactAgent {

    private static final Pattern SQL_BLOCK =
            Pattern.compile("```(?:sql)?\\s*([\\s\\S]*?)```", Pattern.CASE_INSENSITIVE);
    private static final String FINAL_ANSWER_MARKER = "Final Answer:";

    private final ChatModel chatModel;
    private final SqlExecutor sqlExecutor;
    private final AppProperties props;

    public record Step(String thoughtAction, String observation) { }

    public record AgentResult(String answer, List<Step> steps, boolean success) { }

    /**
      * Runs the ReAct loop to answer a question about tabular data.
      *
      * @param userQuery   original question from the user
      * @param schemaHits  retrieved schema context
      * @param cellHits    retrieved cell value context
      * @param tableName   SQLite table name: "data_{fileId}"
      * @param stepCallback optional callback invoked after each step (for SSE streaming)
      */
    public AgentResult run(
            String userQuery,
            List<SearchHit> schemaHits,
            List<SearchHit> cellHits,
            String tableName,
            Consumer<Step> stepCallback
    ) {
        int maxIter = props.getMaxReactIterations();
        String systemPrompt = buildSystemPrompt(maxIter);
        String initialUserMessage = buildInitialMessage(userQuery, schemaHits, cellHits, tableName);

        List<Message> messages = new ArrayList<>();
        List<Step> steps = new ArrayList<>();

        messages.add(new UserMessage(initialUserMessage));

        for (int iter = 0; iter < maxIter; iter++) {
            String response = callLlm(systemPrompt, messages);
            messages.add(new AssistantMessage(response));

            if (response.contains(FINAL_ANSWER_MARKER)) {
                String answer = extractFinalAnswer(response);
                log.debug("ReAct finished in {} iterations", iter + 1);
                return new AgentResult(answer, steps, true);
            }

            // Extract and execute SQL
            String sql = extractSql(response);
            SqlExecutor.ExecutionResult execResult = sqlExecutor.execute(sql);
            String observation = execResult.success()
                    ? "Result:\n" + execResult.output()
                    : execResult.output();

            Step step = new Step(response, observation);
            steps.add(step);

            if (stepCallback != null) {
                stepCallback.accept(step);
            }

            // Feed observation back to the model
            messages.add(new UserMessage("Observation: " + observation));
            log.debug("ReAct step {}: SQL executed, success={}", iter + 1, execResult.success());
        }

        // Exceeded max iterations - force final answer
        messages.add(new UserMessage(
                "You have reached the iteration limit. "
                + "Please give your Final Answer now based on your observations so far."));
        String finalResponse = callLlm(systemPrompt, messages);
        String answer = finalResponse.contains(FINAL_ANSWER_MARKER)
                ? extractFinalAnswer(finalResponse)
                : finalResponse;

        return new AgentResult(answer, steps, false);
    }

    private String callLlm(String systemPrompt, List<Message> messages) {
        List<Message> fullMessages = new ArrayList<>();
        fullMessages.add(new SystemMessage(systemPrompt));
        fullMessages.addAll(messages);

        return chatModel.call(
                new Prompt(fullMessages,
                        OpenAiChatOptions.builder()
                                .temperature(0.0)
                                .build())
        ).getResult().getOutput().getText();
    }

    private String buildSystemPrompt(int maxIter) {
        return """
                You are a data analyst. Answer questions about tabular data by writing and executing SQL queries.
                The data is loaded into a SQLite table. All column values are stored as TEXT.

                Work in a loop (max %d iterations):
                    Thought: reason about what to do next
                    Action:
                    ```sql
                    SELECT ...
                    ```
                    Observation: [system provides the SQL result]
                    ... repeat ...
                    Final Answer: your concise answer in plain language

                Rules:
                - Only use SELECT statements
                - Always wrap column names in double quotes: "column name"
                - For numeric comparisons, use CAST("column" AS REAL)
                - For date comparisons, use string comparison (ISO format: YYYY-MM-DD)
                - Assign your answer after "Final Answer:" on the last line
                - The Final Answer should be in the same language as the user's question
                """.formatted(maxIter);
    }

    private String buildInitialMessage(
            String userQuery, List<SearchHit> schemaHits, List<SearchHit> cellHits, String tableName) {

        StringBuilder sb = new StringBuilder();
        sb.append("Table name: ").append(tableName).append("\n\n");

        sb.append("=== Retrieved column information ===\n");
        for (SearchHit hit : schemaHits) {
            sb.append("Column: ").append(hit.getColumnName());
            sb.append(" | Type: ").append(hit.getKind());
            // Parse metadata JSON for min/max/top_values if present
            if (hit.getMetadata() != null && hit.getMetadata().contains("min_val")) {
                sb.append(" | ").append(hit.getMetadata());
            }
            sb.append("\n");
        }

        sb.append("\n=== Retrieved relevant cell values ===\n");
        for (SearchHit hit : cellHits) {
            sb.append(hit.getColumnName()).append(": ").append(hit.getCellValue()).append("\n");
        }

        sb.append("\nQuestion: ").append(userQuery);
        return sb.toString();
    }

    private String extractSql(String response) {
        Matcher m = SQL_BLOCK.matcher(response);
        if (m.find()) {
            return m.group(1).strip();
        }
        // Fallback: extract everything after "Action:"
        int actionIdx = response.indexOf("Action:");
        if (actionIdx >= 0) {
            return response.substring(actionIdx + 7).strip();
        }
        return response.strip();
    }

    private String extractFinalAnswer(String response) {
        int idx = response.indexOf(FINAL_ANSWER_MARKER);
        if (idx >= 0) {
            return response.substring(idx + FINAL_ANSWER_MARKER.length()).strip();
        }
        return response.strip();
    }
}
