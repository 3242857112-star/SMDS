package com.dormitory.common.page;

import com.baomidou.mybatisplus.core.metadata.OrderItem;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.dormitory.exception.BusinessException;
import org.springframework.http.HttpStatus;

/** Bind with @ModelAttribute or construct from two optional paging parameters. */
public record PageRequest(Long pageNum, Integer pageSize, String sort, String direction) {
    public static final int MAX_SIZE = 100;

    public PageRequest {
        pageNum = pageNum == null ? 1L : pageNum;
        pageSize = pageSize == null ? 10 : pageSize;
        sort = sort == null ? "createdAt" : sort;
        direction = direction == null ? "DESC" : direction;
        if (pageNum < 1 || pageSize < 1 || pageSize > MAX_SIZE
                || pageNum - 1 > Long.MAX_VALUE / pageSize
                || !"createdAt".equals(sort) || !("ASC".equals(direction) || "DESC".equals(direction))) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "分页或排序参数无效");
        }
    }

    public <T> Page<T> toMyBatisPage() {
        var page = new Page<T>(pageNum, pageSize);
        // Keep every scope JOIN/predicate in the count SQL.
        page.setOptimizeCountSql(false);
        boolean ascending = "ASC".equals(direction);
        page.addOrder(ascending ? OrderItem.asc("q.created_at") : OrderItem.desc("q.created_at"),
                      ascending ? OrderItem.asc("q.id") : OrderItem.desc("q.id"));
        return page;
    }
}
