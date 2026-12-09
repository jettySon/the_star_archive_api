package dev.stararchive.api.adapter.draw;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.ObjectWriter;
import dev.stararchive.api.domain.TarotDrawSession.Card;
import java.util.List;

final class TarotLayoutJson {
    private final ObjectReader reader;
    private final ObjectWriter writer;

    TarotLayoutJson(ObjectMapper mapper) {
        reader = mapper.readerFor(new TypeReference<List<Card>>() {});
        writer = mapper.writerFor(new TypeReference<List<Card>>() {});
    }

    String write(List<Card> layout) {
        try {
            return writer.writeValueAsString(layout);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Tarot layout cannot be written.", exception);
        }
    }

    List<Card> read(String json) {
        try {
            return reader.readValue(json);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Stored tarot layout cannot be read.", exception);
        }
    }
}
