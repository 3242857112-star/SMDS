package com.dormitory.modules.accommodation;

import com.dormitory.modules.accommodation.domain.Accommodation;
import com.dormitory.modules.accommodation.domain.AccommodationLog;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.springframework.http.HttpStatus.*;

final class AccommodationQueries {
    private final AccommodationRepository repository;

    AccommodationQueries(AccommodationRepository repository) {
        this.repository = repository;
    }

    Page list(AccommodationAccess.Actor actor, int pageNum, int pageSize) {
        if (pageNum < 1 || pageSize < 1 || pageSize > 100) {
            throw new ResponseStatusException(BAD_REQUEST, "页码或每页条数无效");
        }
        return new Page(repository.list(actor, pageSize, (long) (pageNum - 1) * pageSize),
                repository.count(actor));
    }

    Accommodation detail(AccommodationAccess.Actor actor, long id) {
        return repository.find(actor, id)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "住宿记录不存在"));
    }

    List<AccommodationLog> logs(AccommodationAccess.Actor actor, long id) {
        detail(actor, id);
        return repository.logs(actor, id);
    }

    public record Page(List<Accommodation> records, long total) {}
}
