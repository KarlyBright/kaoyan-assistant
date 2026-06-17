package com.frontier.kaoyan.backend.chat.glm;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class GlmStreamParserTest {

    private final GlmStreamParser parser = new GlmStreamParser(new ObjectMapper());

    @Test
    void parseLineReturnsContentChunk() {
        GlmStreamParser.ParsedChunk parsedChunk = parser.parseLine(
            "data: {\"choices\":[{\"delta\":{\"content\":\"你好\"}}]}"
        );

        assertThat(parsedChunk.type()).isEqualTo(GlmStreamParser.Type.CONTENT);
        assertThat(parsedChunk.content()).isEqualTo("你好");
    }

    @Test
    void parseLineReturnsDoneChunk() {
        GlmStreamParser.ParsedChunk parsedChunk = parser.parseLine("data: [DONE]");

        assertThat(parsedChunk.type()).isEqualTo(GlmStreamParser.Type.DONE);
    }

    @Test
    void parseLineIgnoresBlankAndNonDataLines() {
        assertThat(parser.parseLine("").type()).isEqualTo(GlmStreamParser.Type.NONE);
        assertThat(parser.parseLine("event: message").type()).isEqualTo(GlmStreamParser.Type.NONE);
    }
}
