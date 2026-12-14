package com.dormitory.modules.visitor;

import com.dormitory.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class VisitorCourseValidationTest {
    @ParameterizedTest
    @CsvSource(value = {
            "/api/visitors | {\"visitorName\":123,\"purpose\":\"test\",\"expectedAt\":\"2026-12-13 10:00:00.000\"}",
            "/api/visitors | {\"visitorName\":\"visitor\",\"purpose\":true,\"expectedAt\":\"2026-12-13 10:00:00.000\"}",
            "/api/visitors | {\"visitorName\":\"visitor\",\"purpose\":\"test\",\"phone\":1234,\"expectedAt\":\"2026-12-13 10:00:00.000\"}",
            "/api/visitors/1/check-in | {\"version\":0,\"remark\":true}",
            "/api/visitors/1/cancel | {\"version\":0,\"cancelReason\":3}"
    }, delimiter = '|')
    void rejectsNonStringTextFields(String path, String body) throws Exception {
        var service = mock(VisitorService.class);
        var mvc = MockMvcBuilders.standaloneSetup(new VisitorController(service, mock(VisitorPorts.class)))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(post(path).contentType("application/json").content(body))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test void invalidDtoIsRejectedBeforeService() throws Exception {
        var service = mock(VisitorService.class);
        var mvc = MockMvcBuilders.standaloneSetup(new VisitorController(service, mock(VisitorPorts.class)))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(post("/api/visitors").contentType("application/json")
                .content("{\"visitorName\":\" \",\"purpose\":\"test\",\"expectedAt\":\"2026-12-13 10:00:00.000\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/visitors/1/check-in").contentType("application/json")
                .content("{\"version\":-1}")).andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }
}
