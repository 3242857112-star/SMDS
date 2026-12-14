package com.dormitory.modules.accommodation;

import com.dormitory.modules.accommodation.domain.Accommodation;
import com.dormitory.modules.accommodation.domain.AccommodationLog;
import com.dormitory.exception.BusinessException;
import com.dormitory.common.page.PageRequest;
import com.dormitory.common.page.PageResult;

import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;

import static org.springframework.http.HttpStatus.*;

@Service
@Profile("db | prod")
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
class AccommodationQueries {
    private final AccommodationRepository repository;

    AccommodationQueries(AccommodationRepository repository) {
        this.repository = repository;
    }

    public PageResult<AccommodationView> list(AccommodationAccess.Actor actor, PageRequest page, AccommodationMapper.Filter filter) {
        long total = repository.count(actor, filter);
        long offset = (page.pageNum() - 1) * page.pageSize();
        var rows = offset >= total ? List.<AccommodationView>of()
                : repository.list(actor, page.pageSize(), offset, page.direction().equals("ASC"), filter)
                        .stream().map(AccommodationView::from).toList();
        return new PageResult<>(rows, total, page.pageNum(), page.pageSize());
    }

    public Accommodation detail(AccommodationAccess.Actor actor, long id) {
        return repository.find(actor, id)
                .orElseThrow(() -> new BusinessException(NOT_FOUND, "住宿记录不存在"));
    }

    public List<AccommodationLog> logs(AccommodationAccess.Actor actor, long id) {
        detail(actor, id);
        return repository.logs(actor, id);
    }

}
