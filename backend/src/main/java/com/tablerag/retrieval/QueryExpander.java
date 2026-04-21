package com.tablerag.retrieval;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.stereotype.Component;

import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class QueryExpander {

    private static final String SYSTEM_PROMPT = """
            You are a query expansion assistant for a tabular data retrieval system.
            Given a user question about an Excel spreadsheet, extract two lists:
            1. schema_queries: keywords that likely match COLUMN NAMES (1-5 items)
            2. cell_queries: keywords that likely match CELL VALUES (1-5 items)

            Rules:
            - Keywords should be specific and directly useful for vector similarity search
            - Do NOT rephrase the question; extract likely matching terms
            - Return ONLY valid JSON with no explanation

            Example:
            User: "What is the total sales for the East region in Q3?"
            Output: {"schema_queries": ["sales", "region", "quarter"], "cell_queries": ["East", "Q3"]}
            """;

    private final ChatModel chatModel;
    private final ObjectMapper objectMapper;

    public record ExpandedQuery(List<String> schemaQueries, List<String> cellQueries) { }

    /**
      * Expands a user query into schema-targeted and cell-targeted keyword lists.
      * Falls back to [userQuery] for both lists on parse failure.
      */
    public ExpandedQuery expand(String userQuery) {
        try {
            String response = chatModel.call(
                    new Prompt(
                            List.of(
                                    new org.springframework.ai.chat.messages.SystemMessage(SYSTEM_PROMPT),
                                    new org.springframework.ai.chat.messages.UserMessage(userQuery)
                            ),
                            OpenAiChatOptions.builder()
                                    .responseFormat(new org.springframework.ai.openai.api.ResponseFormat(
                                            org.springframework.ai.openai.api.ResponseFormat.Type.JSON_OBJECT, null))
                                    .temperature(0.0)
                                    .build()
                    )
            ).getResult().getOutput().getText();

            return parse(response, userQuery);
        } catch (Exception e) {
            log.warn("Query expansion failed, using fallback: {}", e.getMessage());
            return new ExpandedQuery(List.of(userQuery), List.of(userQuery));
        }
    }

    private ExpandedQuery parse(String raw, String fallback) {
        try {
            JsonNode root = objectMapper.readTree(raw);
            List<String> schemaQ = toStringList(root.get("schema_queries"), fallback);
            List<String> cellQ = toStringList(root.get("cell_queries"), fallback);
            return new ExpandedQuery(schemaQ, cellQ);
        } catch (Exception e) {
            log.warn("Failed to parse query expansion JSON: {}", e.getMessage());
            return new ExpandedQuery(List.of(fallback), List.of(fallback));
        }
    }

    private List<String> toStringList(JsonNode node, String fallback) {
        if (node == null || !node.isArray() || node.isEmpty()) {
            return List.of(fallback);
        }
        List<String> result = new java.util.ArrayList<>();
        for (JsonNode item : node) {
            String s = item.asText().trim();
            if (!s.isBlank()) {
                result.add(s);
            }
        }
        return result.isEmpty() ? List.of(fallback) : result.subList(0, Math.min(result.size(), 5));
    }
}
