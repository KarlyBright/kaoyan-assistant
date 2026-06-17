package com.frontier.kaoyan.backend;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

public final class JsonTestUtils {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private JsonTestUtils() {
    }

    public static String readJsonPath(String json, String path) throws Exception {
        JsonNode node = OBJECT_MAPPER.readTree(json);
        String cleaned = path.replace("$.", "");
        for (String segment : cleaned.split("\\.")) {
            node = node.path(segment);
        }
        return node.asText();
    }
}
