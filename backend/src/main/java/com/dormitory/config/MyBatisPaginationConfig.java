package com.dormitory.config;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.autoconfigure.ConfigurationCustomizer;
import com.dormitory.common.mapper.StringListJsonTypeHandler;
import com.dormitory.common.page.PageRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class MyBatisPaginationConfig {
    @Bean ConfigurationCustomizer imageUrlsHandler(ObjectMapper json) {
        // Register the instance by handler class only; do not bind List globally.
        return configuration -> configuration.getTypeHandlerRegistry().register(
                (Class<java.util.List<String>>) null, null, new StringListJsonTypeHandler(json));
    }

    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor() {
        var pagination = new PaginationInnerInterceptor(DbType.MYSQL);
        pagination.setMaxLimit((long) PageRequest.MAX_SIZE);
        pagination.setOverflow(false);
        var interceptor = new MybatisPlusInterceptor();
        interceptor.addInnerInterceptor(pagination);
        return interceptor;
    }
}
