package com.dormitory.modules.room;

import com.dormitory.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RoomCapacityJsonTest {
    private final RoomService service = mock(RoomService.class);
    private final org.springframework.test.web.servlet.MockMvc mvc =
            MockMvcBuilders.standaloneSetup(new RoomController(service))
                    .setControllerAdvice(new GlobalExceptionHandler()).build();

    private static final String ROOM = "{\"roomNo\":\"STG2_TEST\",\"floorNo\":1,\"roomType\":\"STANDARD\"";

    @Test
    void acceptsIntegerCapacity() throws Exception {
        mvc.perform(put("/api/rooms/6").contentType("application/json")
                .content(ROOM + ",\"capacity\":4}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200));
        verify(service).update(eq("6"), eq(new RoomInput("STG2_TEST", 1, "STANDARD", 4)));
    }

    @ParameterizedTest
    @ValueSource(strings = {",\"capacity\":\"4\"", ",\"capacity\":null", ",\"capacity\":4.5", ",\"capacity\":-1", ""})
    void rejectsInvalidCapacityBeforeCallingService(String capacity) throws Exception {
        mvc.perform(put("/api/rooms/6").contentType("application/json").content(ROOM + capacity + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.data").doesNotExist());
        verifyNoInteractions(service);
    }
}
