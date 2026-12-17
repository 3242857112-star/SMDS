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
import org.springframework.http.ResponseEntity;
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

    @Test void unsupportedMethodUsesResultAndPreservesAllow() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new Api())
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(patch("/probe"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string("Allow", org.hamcrest.Matchers.containsString("GET")))
                .andExpect(header().string("Allow", org.hamcrest.Matchers.containsString("POST")))
                .andExpect(jsonPath("$.code").value(405));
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

    @Test void creationAndStateActionsUseDifferentSuccessStatuses() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new Api()).build();
        mvc.perform(post("/probe").contentType("application/json").content("{\"title\":\"sample\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.code").value(201))
                .andExpect(jsonPath("$.data.id").value("9007199254740993"));
        mvc.perform(post("/probe/9007199254740993/close"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.status").value("CLOSED"));
        mvc.perform(delete("/probe/9007199254740993"))
                .andExpect(status().isNoContent()).andExpect(content().string(""));
    }

    @RestController
    static class Api {
        record Request(@NotBlank String title) {}
        record ProbeVo(String id, String status) {}
        @PostMapping("/probe") ResponseEntity<Result<ProbeVo>> post(@Valid @RequestBody Request input) {
            var vo = new ProbeVo(ApiIds.format(9007199254740993L), "CREATED");
            return ResponseEntity.status(HttpStatus.CREATED).body(Result.created(vo));
        }
        @PostMapping("/probe/{id}/close") Result<ProbeVo> close(@PathVariable String id) {
            return Result.success(new ProbeVo(ApiIds.format(ApiIds.parse(id)), "CLOSED"));
        }
        @DeleteMapping("/probe/{id}") ResponseEntity<Void> deleteProbe() {
            return ResponseEntity.noContent().build();
        }
        @GetMapping("/probe") Result<String> get(@RequestParam LocalDateTime expectedAt) {
            return Result.success(BusinessTime.format(expectedAt));
        }
        @GetMapping("/probe/page") Result<Integer> page(@ModelAttribute PageRequest page) {
            return Result.success(page.pageSize());
        }
    }
}
