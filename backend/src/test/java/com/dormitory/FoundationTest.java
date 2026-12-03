package com.dormitory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
@SpringBootTest
@AutoConfigureMockMvc
class FoundationTest {
 @Autowired MockMvc mvc;
 @Test void startsWithoutDatabaseAndReturnsHealth() throws Exception {
  mvc.perform(get("/api/health")).andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200)).andExpect(jsonPath("$.data.status").value("UP"));
 }
 @Test void unknownEndpointUsesUnifiedNotFound() throws Exception {
  mvc.perform(get("/api/missing")).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value(404));
 }
}
