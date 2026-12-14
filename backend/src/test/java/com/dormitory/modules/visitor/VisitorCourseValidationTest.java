package com.dormitory.modules.visitor;

import com.dormitory.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class VisitorCourseValidationTest {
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
