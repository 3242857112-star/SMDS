package com.dormitory.foundation.support;

import com.dormitory.modules.room.RoomLocks;
import java.sql.SQLException;
import java.util.function.Consumer;
import org.aopalliance.intercept.MethodInterceptor;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.config.BeanPostProcessor;

/** Installed exclusively by CourseServer. Never record arguments, SQL text or messages. */
final class MoveTrace implements BeanPostProcessor {
    private final Consumer<String> sink;
    MoveTrace(Consumer<String> sink) { this.sink = sink; }

    static String failure(Throwable t) {
        for (int i = 0; t != null && i < 16; i++, t = t.getCause()) {
            if (t instanceof SQLException sql) {
                String state = sql.getSQLState();
                return "SQL code=" + sql.getErrorCode() + " state=" +
                    (state != null && state.matches("[0-9A-Z]{5}") ? state : "NA");
            }
        }
        return "NON_SQL";
    }

    @Override public Object postProcessAfterInitialization(Object bean, String name) {
        if (!(bean instanceof RoomLocks)) return bean;
        ProxyFactory factory = new ProxyFactory(bean);
        factory.setProxyTargetClass(true);
        factory.addAdvice((MethodInterceptor) call -> {
            if (!call.getMethod().getName().equals("changeOccupiedCount")) return call.proceed();
            String tag = "COUNT case=" + CourseEvidence.caseId() +
                    ((int)call.getArguments()[1] == -1 ? " DECREMENT " : " INCREMENT ");
            sink.accept(tag + "BEGIN");
            Object result;
            try {
                result = call.proceed();
            } catch (Throwable error) {
                sink.accept(tag + failure(error));
                throw error;
            }
            // RoomLocks returns only after exactly one affected row. Commit is recorded separately.
            sink.accept(tag + "rows=1");
            return result;
        });
        return factory.getProxy();
    }
}
