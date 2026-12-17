package com.dormitory.modules.room;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.constraints.*;
import java.io.IOException;

public record RoomInput(@NotBlank @Size(max = 20) String roomNo,
                        @NotNull @Min(-5) @Max(100) Integer floorNo,
                        @NotNull @Pattern(regexp = "STANDARD|ACCESSIBLE") String roomType,
                        @JsonDeserialize(using = JsonInteger.class)
                        @NotNull @Min(1) @Max(16) Integer capacity) {
    public static final class JsonInteger extends JsonDeserializer<Integer> {
        @Override
        public Integer deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            if (!parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
                return context.reportInputMismatch(Integer.class, "Expected a JSON integer for room capacity");
            }
            return parser.getIntValue();
        }
    }
}
