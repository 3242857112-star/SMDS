package com.dormitory.foundation.business;

import java.sql.SQLException;
import java.time.LocalDateTime;
import com.dormitory.common.ApiIds;
import com.dormitory.common.page.PageRequest;
import com.dormitory.common.time.BusinessTime;
import com.dormitory.exception.*;
import com.dormitory.response.Result;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.format.support.DefaultFormattingConversionService;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class BusinessApiTest {
    @Test void businessIdsPreservePrecisionAndRejectMalformedInput() {
        assertEquals(9007199254740993L, ApiIds.parse("9007199254740993"));
        assertEquals("9223372036854775807", ApiIds.format(Long.MAX_VALUE));
        for (String invalid : java.util.List.of("0", "01", "-1", "1.0", " 1", "9223372036854775808")) {
            assertEquals(HttpStatus.BAD_REQUEST, assertThrows(BusinessException.class,
                    () -> ApiIds.parse(invalid)).getStatus());
        }
    }

    @Test void validPagingAndOnlyFixedStableOrdering() {
        var defaults = new PageRequest(null, null, null, null);
        assertEquals(1L, defaults.pageNum());
        assertEquals(10, defaults.pageSize());
        var page = defaults.toMyBatisPage();
        assertEquals("q.created_at", page.orders().get(0).getColumn());
        assertEquals("q.id", page.orders().get(1).getColumn());
        assertFalse(page.orders().get(0).isAsc());
        assertTrue(new PageRequest(1L, 100, "createdAt", "ASC").toMyBatisPage().orders().get(0).isAsc());
        assertBadPage(0L, 1, null, null);
        assertBadPage(1L, 0, null, null);
        assertBadPage(1L, 101, null, null);
        assertBadPage(Long.MAX_VALUE, 100, null, null);
        assertBadPage(1L, 1, "q.id DESC", "ASC");
        assertBadPage(1L, 1, "createdAt", "ASC LIMIT 1");
    }

    private static void assertBadPage(long number, int size, String sort, String direction) {
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(BusinessException.class,
                () -> new PageRequest(number, size, sort, direction)).getStatus());
    }

    @Test void mvcUsesResultForInputFailuresAndTimeValidation() throws Exception {
        var conversion = new DefaultFormattingConversionService();
        conversion.addConverter(String.class, LocalDateTime.class, BusinessTime::parse);
        var mvc = MockMvcBuilders.standaloneSetup(new Api())
                .setConversionService(conversion).setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(post("/probe").contentType("application/json").content("{\"title\":\"\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(400));
        mvc.perform(get("/probe").param("expectedAt", "2026-02-29 10:00:00.001"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(400));
        mvc.perform(get("/probe").param("expectedAt", "2024-02-29 10:00:00.001"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data").value("2024-02-29 10:00:00.001"));
        mvc.perform(get("/probe/page").param("pageSize", "101"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(400));
        mvc.perform(get("/probe/page").param("pageNum", "999999999999999999999"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(400));
    }

    @Test void databaseResponsesClassifyOnlyKnownPairsAndHideDetails() {
        var handler = new GlobalExceptionHandler();
        for (var e : new SQLException[]{new SQLException("private SQL", "23000", 1062),
                new SQLException("private SQL", "23000", 1451), new SQLException("private SQL", "40001", 1213),
                new SQLException("private SQL", "40001", 1205), new SQLException("private SQL", "HY000", 1205)}) {
            var reply = handler.database(new DataIntegrityViolationException("private SQL", e));
            assertEquals(409, reply.getStatusCode().value());
            assertFalse(reply.getBody().message().contains("private SQL"));
        }
        var disconnected = new SQLException("private address", "08001", 0);
        disconnected.setNextException(new SQLException("mixed", "23000", 1062));
        assertEquals(500, handler.database(new DataIntegrityViolationException("mixed", disconnected)).getStatusCode().value());
        assertEquals(500, handler.database(new DataIntegrityViolationException("check",
                new SQLException("check", "HY000", 3819))).getStatusCode().value());
    }

    @RestController
    static class Api {
        record Request(@NotBlank String title) {}
        @PostMapping("/probe") Result<String> post(@Valid @RequestBody Request input) { return Result.success(input.title()); }
        @GetMapping("/probe") Result<String> get(@RequestParam LocalDateTime expectedAt) {
            return Result.success(BusinessTime.format(expectedAt));
        }
        @GetMapping("/probe/page") Result<Integer> page(@ModelAttribute PageRequest page) {
            return Result.success(page.pageSize());
        }
    }
}
