package com.dormitory.modules.repair;

import com.dormitory.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RepairCourseTest {
    @Test void invalidRequestCannotReachRepairService() throws Exception {
        var service = mock(RepairService.class);
        var mvc = MockMvcBuilders.standaloneSetup(new RepairController(service))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(post("/api/repairs").contentType("application/json")
                .content("{\"category\":\"WATER\",\"title\":\" \",\"description\":\"Synthetic\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }
}
