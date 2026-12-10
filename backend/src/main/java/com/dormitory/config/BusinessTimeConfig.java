package com.dormitory.config;

import java.io.IOException;
import java.time.LocalDateTime;
import com.dormitory.common.time.BusinessTime;
import com.fasterxml.jackson.core.*;
import com.fasterxml.jackson.databind.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.*;
import org.springframework.format.FormatterRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class BusinessTimeConfig implements WebMvcConfigurer {
    @Override public void addFormatters(FormatterRegistry registry) {
        registry.addConverter(String.class, LocalDateTime.class, BusinessTime::parse);
    }

    @Bean Jackson2ObjectMapperBuilderCustomizer businessDateTimeJson() {
        return builder -> {
            builder.serializerByType(LocalDateTime.class, new JsonSerializer<LocalDateTime>() {
                @Override public void serialize(LocalDateTime time, JsonGenerator json, SerializerProvider provider)
                        throws IOException {
                    json.writeString(BusinessTime.format(time));
                }
            });
            builder.deserializerByType(LocalDateTime.class, new JsonDeserializer<LocalDateTime>() {
                @Override public LocalDateTime deserialize(JsonParser json, DeserializationContext context)
                        throws IOException {
                    if (!json.hasToken(JsonToken.VALUE_STRING)) {
                        return context.reportInputMismatch(LocalDateTime.class, "Expected business time string");
                    }
                    try {
                        return BusinessTime.parse(json.getText());
                    } catch (java.time.format.DateTimeParseException invalid) {
                        return context.reportInputMismatch(LocalDateTime.class, "Invalid business time");
                    }
                }
            });
        };
    }
}
