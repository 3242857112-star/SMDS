package com.dormitory.config;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import com.dormitory.common.mapper.StringListJsonTypeHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BusinessSerializationTest {
    @Test void businessTimeJsonAcceptsExactlyThreeFractionalDigits() throws Exception {
        var builder = new Jackson2ObjectMapperBuilder();
        new BusinessTimeConfig().businessDateTimeJson().customize(builder);
        ObjectMapper json = builder.build();
        var time = LocalDateTime.of(2024, 2, 29, 10, 0, 0, 123_000_000);
        assertEquals(time, json.readValue("\"2024-02-29 10:00:00.123\"", LocalDateTime.class));
        assertEquals("\"2024-02-29 10:00:00.123\"", json.writeValueAsString(time));
        for (String bad : List.of("\"2024-02-29 10:00:00\"", "\"2024-02-29 10:00:00.1234\"",
                "\"2024-02-29 10:00:00.123Z\"", "\"2025-02-29 10:00:00.123\"", "123")) {
            assertThrows(com.fasterxml.jackson.databind.JsonMappingException.class,
                    () -> json.readValue(bad, LocalDateTime.class));
        }
        assertNull(json.readValue("null", LocalDateTime.class));
    }

    @Test void imageUrlsHandlerPreservesNullAndOnlyAcceptsStringArrays() throws Exception {
        var json = new ObjectMapper();
        var config = new com.baomidou.mybatisplus.core.MybatisConfiguration();
        new MyBatisPaginationConfig().imageUrlsHandler(json).customize(config);
        var registry = config.getTypeHandlerRegistry();
        assertFalse(registry.hasTypeHandler(List.class));
        var handler = registry.getMappingTypeHandler(StringListJsonTypeHandler.class);
        assertInstanceOf(StringListJsonTypeHandler.class, handler);
        var rows = mock(ResultSet.class);
        when(rows.getString(1)).thenReturn(null, "[]", "[\"中文\\\"x\"]", "[1]", "[null]", "[] []");
        assertNull(handler.getResult(rows, 1));
        assertEquals(List.of(), handler.getResult(rows, 1));
        assertEquals(List.of("中文\"x"), handler.getResult(rows, 1));
        for (int i = 0; i < 3; i++) {
            var error = assertThrows(org.apache.ibatis.executor.result.ResultMapException.class,
                    () -> handler.getResult(rows, 1));
            assertInstanceOf(SQLException.class, error.getCause());
        }
    }
}
