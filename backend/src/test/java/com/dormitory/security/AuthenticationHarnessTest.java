package com.dormitory.security;

import javax.sql.DataSource;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AuthenticationHarnessTest {
    @Test void realIntegrationHarnessStartsWithZeroDatabaseCalls() throws Exception {
        var source = mock(DataSource.class);
        try (var context = new AnnotationConfigWebApplicationContext()) {
            context.setServletContext(new MockServletContext());
            context.addBeanFactoryPostProcessor(factory -> factory.registerSingleton("guardedIdentityDataSource", source));
            context.register(AuthenticationMySqlIT.HttpHarness.class);
            context.refresh();
            var mvc = MockMvcBuilders.webAppContextSetup(context)
                    .addFilters(context.getBean("springSessionRepositoryFilter", Filter.class),
                            context.getBean("springSecurityFilterChain", Filter.class)).build();
            mvc.perform(get("/api/auth/csrf")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.token").isNotEmpty());
            mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
            mvc.perform(post("/api/auth/login")).andExpect(status().isForbidden());
            verify(source, never()).getConnection();
        }
    }
}
