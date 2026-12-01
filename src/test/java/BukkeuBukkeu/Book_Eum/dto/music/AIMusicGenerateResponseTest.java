package BukkeuBukkeu.Book_Eum.dto.music;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AIMusicGenerateResponseTest {

    @Test
    void deserializesPythonMetadataHeaderWithBatchSize() throws Exception {
        String json = """
                {
                  "isbn": "9780000000000",
                  "chapter_number": 1,
                  "main_mood": "melancholic",
                  "final_prompt": "melancholic, ambient, with piano",
                  "selected_genres": ["ambient"],
                  "selected_instruments": ["piano"],
                  "selected_tempo": ["slow"],
                  "selected_keywords": ["gentle"],
                  "generation_time_sec": 42.5,
                  "batch_size": 4
                }
                """;
        String header = URLEncoder.encode(json, StandardCharsets.UTF_8);

        AIMusicGenerateResponse response = new ObjectMapper().readValue(
                URLDecoder.decode(header, StandardCharsets.UTF_8),
                AIMusicGenerateResponse.class
        );

        assertEquals(4, response.getBatchSize());
        assertEquals("9780000000000", response.getIsbn());
        assertEquals(1, response.getChapterNumber());
        assertEquals(42.5, response.getGenerationTimeSec());
        assertEquals("melancholic", response.toAnalysis().getMainMood());
    }
}
