package com.dormitory.exception;

import java.sql.SQLException;
import java.util.*;

final class DatabaseConflict {
    private DatabaseConflict() {}

    static Optional<String> message(Throwable error) {
        var pending = new ArrayDeque<Throwable>();
        var seen = Collections.newSetFromMap(new IdentityHashMap<Throwable, Boolean>());
        pending.add(error);
        String conflict = null;
        while (!pending.isEmpty() && seen.size() < 24) {
            var current = pending.removeFirst();
            if (!seen.add(current)) continue;
            if (current instanceof SQLException sql) {
                String state = sql.getSQLState();
                if (state != null && (state.startsWith("08") || state.startsWith("28"))) return Optional.empty();
                int code = sql.getErrorCode();
                if (code == 1062 && "23000".equals(state)) conflict = "资源已存在或已被占用";
                if ((code == 1451 || code == 1452) && "23000".equals(state)) conflict = "资源关联冲突";
                if ((code == 1213 && "40001".equals(state))
                        || (code == 1205 && ("HY000".equals(state) || "40001".equals(state)))) {
                    conflict = "数据正在被修改，请稍后重试";
                }
                if (sql.getNextException() != null) pending.add(sql.getNextException());
            }
            if (current.getCause() != null) pending.add(current.getCause());
        }
        return pending.isEmpty() ? Optional.ofNullable(conflict) : Optional.empty();
    }
}
