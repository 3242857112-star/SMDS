package com.dormitory.common.mapper;

import java.sql.*;
import java.util.*;
import com.fasterxml.jackson.databind.*;
import org.apache.ibatis.type.*;

/** Bind explicitly to repair.image_urls in the mapper, never globally to List. */
public final class StringListJsonTypeHandler extends BaseTypeHandler<List<String>> {
    private final ObjectMapper json;

    public StringListJsonTypeHandler() {
        this(new ObjectMapper());
    }

    public StringListJsonTypeHandler(ObjectMapper json) {
        this.json = Objects.requireNonNull(json);
    }

    @Override public void setNonNullParameter(PreparedStatement ps, int index, List<String> value, JdbcType jdbcType)
            throws SQLException {
        if (value.size() > 5 || value.stream().anyMatch(item -> !(item instanceof String))) {
            throw new SQLException("Invalid image URL array");
        }
        try {
            ps.setString(index, json.writeValueAsString(value));
        } catch (com.fasterxml.jackson.core.JsonProcessingException invalid) {
            throw new SQLException("Invalid image URL array");
        }
    }

    @Override public List<String> getNullableResult(ResultSet rs, String name) throws SQLException {
        return read(rs.getString(name));
    }
    @Override public List<String> getNullableResult(ResultSet rs, int index) throws SQLException {
        return read(rs.getString(index));
    }
    @Override public List<String> getNullableResult(CallableStatement cs, int index) throws SQLException {
        return read(cs.getString(index));
    }

    private List<String> read(String value) throws SQLException {
        if (value == null) return null;
        try {
            JsonNode node = json.reader().with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readTree(value);
            if (node != null && node.isArray() && node.size() <= 5) {
                var result = new ArrayList<String>();
                for (var item : node) {
                    if (!item.isTextual()) throw new SQLException("Invalid image URL array");
                    result.add(item.textValue());
                }
                return List.copyOf(result);
            }
        } catch (com.fasterxml.jackson.core.JsonProcessingException invalid) {
            throw new SQLException("Invalid image URL array");
        }
        throw new SQLException("Invalid image URL array");
    }
}
