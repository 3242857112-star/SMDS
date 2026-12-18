package com.dormitory.modules.visitor;

import java.io.IOException;
import java.util.List;
import jakarta.validation.constraints.*;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;

public final class VisitorApi {
    private VisitorApi() {}

    public record Create(@JsonDeserialize(using = StringOnly.class) @NotBlank @Size(max = 50) String visitorName,
                         @JsonDeserialize(using = StringOnly.class) @Size(max = 20) String phone,
                         @JsonDeserialize(using = StringOnly.class) @NotBlank @Size(max = 255) String purpose,
                         @NotBlank @Pattern(regexp = "[0-9]{4}-[0-9]{2}-[0-9]{2} [0-9]{2}:[0-9]{2}:[0-9]{2}\\.[0-9]{3}")
                         @JsonDeserialize(using = StringOnly.class) String expectedAt,
                         @Pattern(regexp = "[1-9][0-9]{0,18}") @JsonDeserialize(using = StringOnly.class) String studentId,
                         @NotBlank @Pattern(regexp = "[1-9][0-9]{0,18}")
                         @JsonDeserialize(using = StringOnly.class) String accommodationId) {
        @JsonAnySetter public void unknown(String key, Object value) { rejectUnknown(); }
    }
    public record Update(@NotNull @Min(0) @Max(4294967295L) @JsonDeserialize(using = IntegerOnly.class) Long version,
                         @JsonDeserialize(using = StringOnly.class) @NotBlank @Size(max = 50) String visitorName,
                         @JsonDeserialize(using = StringOnly.class) @Size(max = 20) String phone,
                         @JsonDeserialize(using = StringOnly.class) @NotBlank @Size(max = 255) String purpose,
                         @NotBlank @Pattern(regexp = "[0-9]{4}-[0-9]{2}-[0-9]{2} [0-9]{2}:[0-9]{2}:[0-9]{2}\\.[0-9]{3}")
                         @JsonDeserialize(using = StringOnly.class) String expectedAt, boolean keepPhone) {
        @JsonAnySetter public void unknown(String key, Object value) { rejectUnknown(); }
    }
    public record Action(@NotNull @Min(0) @Max(4294967295L) @JsonDeserialize(using = IntegerOnly.class) Long version,
                         @JsonDeserialize(using = StringOnly.class) @Size(max = 255) String remark) {
        @JsonAnySetter public void unknown(String key, Object value) { rejectUnknown(); }
    }
    public record Cancel(@NotNull @Min(0) @Max(4294967295L) @JsonDeserialize(using = IntegerOnly.class) Long version,
                         @JsonDeserialize(using = StringOnly.class) @NotBlank @Size(max = 255) String cancelReason) {
        @JsonAnySetter public void unknown(String key, Object value) { rejectUnknown(); }
    }
    private static void rejectUnknown() { throw new IllegalArgumentException("Unsupported visitor request field"); }

    public static final class StringOnly extends JsonDeserializer<String> {
        @Override public String deserialize(JsonParser input, DeserializationContext context) throws IOException {
            if (!input.hasToken(JsonToken.VALUE_STRING)) return context.reportInputMismatch(String.class, "Expected string");
            return input.getText();
        }
    }

    public static final class IntegerOnly extends JsonDeserializer<Long> {
        @Override public Long deserialize(JsonParser input, DeserializationContext context) throws IOException {
            if (!input.hasToken(JsonToken.VALUE_NUMBER_INT)) return context.reportInputMismatch(Long.class, "Expected integer version");
            return input.getLongValue();
        }
    }

    public record Query(Long pageNum, Integer pageSize, String sort, String direction, String status,
                        String studentId, String roomId, String buildingId, String expectedFrom,
                        String expectedTo, String visitorName) {}
    public record VisitorVO(String id, String visitorName, String phoneMasked, String studentId, String studentName,
                            String roomId, String roomNo, String buildingId, String buildingName, String purpose,
                            String expectedAt, String enteredAt, String leftAt, String status, String registeredBy,
                            String registeredByName, long version, String createdAt, String updatedAt,
                            String cancelledAt, String cancelledBy, String cancelledByName, String cancelReason, String accommodationId) {}
    public record VisitorLogVO(String id, String visitorId, String operatorId, String operatorName, String action,
                               String operatedAt, String remark, String createdAt) {}
    public record VisitorDetailVO(@com.fasterxml.jackson.annotation.JsonUnwrapped VisitorVO visitor,
                                  List<VisitorLogVO> logs) {}
    public record VisitorPageVO(List<VisitorVO> records, long total, long pageNum, int pageSize) {}
}
