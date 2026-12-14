package com.dormitory.common.page;

import java.util.List;
import com.baomidou.mybatisplus.core.metadata.IPage;

public record PageResult<T>(List<T> records, long total, long pageNum, long pageSize) {
    public PageResult {
        records = List.copyOf(records);
        if (total < 0 || pageNum < 1 || pageSize < 1 || pageSize > PageRequest.MAX_SIZE) {
            throw new IllegalArgumentException("Invalid page response");
        }
    }

    public static <T> PageResult<T> from(IPage<T> page) {
        return new PageResult<>(page.getRecords(), page.getTotal(), page.getCurrent(), page.getSize());
    }
}
