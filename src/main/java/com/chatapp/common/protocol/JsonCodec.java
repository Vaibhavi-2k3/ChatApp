package com.chatapp.common.protocol;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

/**
 * Thread-safe JSON serializer/deserializer for newline-delimited socket frames.
 */
public final class JsonCodec {
    private static final ObjectMapper MAPPER = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .setSerializationInclusion(JsonInclude.Include.NON_NULL);

    private JsonCodec() {
    }

    public static String encode(Packet packet) {
        try {
            return MAPPER.writeValueAsString(packet);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize packet", e);
        }
    }

    public static Packet decode(String line) throws JsonProcessingException {
        return MAPPER.readValue(line, Packet.class);
    }
}
