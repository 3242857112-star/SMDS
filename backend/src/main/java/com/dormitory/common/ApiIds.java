package com.dormitory.common;

import com.dormitory.exception.BusinessException;
import org.springframework.http.HttpStatus;

/** IDs cross the API boundary as positive, canonical decimal strings. */
public final class ApiIds {
    private ApiIds() {}

    public static long parse(String text) {
        if (text != null && text.matches("[1-9][0-9]{0,18}")) {
            try {
                return Long.parseLong(text);
            } catch (NumberFormatException outOfRange) {
                // Values above signed BIGINT are invalid input.
            }
        }
        throw new BusinessException(HttpStatus.BAD_REQUEST, "资源编号无效");
    }

    public static String format(long value) {
        if (value <= 0) {
            throw new IllegalArgumentException("Invalid persistent ID");
        }
        return Long.toString(value);
    }
}
