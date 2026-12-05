package com.dormitory.modules.accommodation;

import com.dormitory.exception.BusinessException;
import com.dormitory.response.Result;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;

import static org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE;
import static org.springframework.http.HttpStatus.UNAUTHORIZED;

@RestController
@RequestMapping("/api/accommodations")
public class AccommodationController {
    private final ObjectProvider<JdbcClient> jdbc;
    private final ObjectProvider<AccommodationAccess> access;
    private final ObjectProvider<AccommodationDependencies> dependencies;
    private final ObjectProvider<PlatformTransactionManager> manager;

    public AccommodationController(ObjectProvider<JdbcClient> jdbc, ObjectProvider<AccommodationAccess> access,
                                   ObjectProvider<AccommodationDependencies> dependencies,
                                   ObjectProvider<PlatformTransactionManager> manager) {
        this.jdbc = jdbc;
        this.access = access;
        this.dependencies = dependencies;
        this.manager = manager;
    }

    @GetMapping
    public Result<?> list(@RequestParam(defaultValue = "1") int pageNum,
                          @RequestParam(defaultValue = "20") int pageSize) {
        var actor = actor();
        return Result.success(queries().list(actor, pageNum, pageSize));
    }

    @GetMapping("/{id}")
    public Result<?> detail(@PathVariable long id) {
        var actor = actor();
        return Result.success(queries().detail(actor, id));
    }

    @GetMapping("/{id}/logs")
    public Result<?> logs(@PathVariable long id) {
        var actor = actor();
        return Result.success(queries().logs(actor, id));
    }

    @PostMapping("/check-in")
    public Result<?> checkIn(@Valid @RequestBody CheckIn body) {
        var actor = actor();
        return Result.success(commands().checkIn(actor, body.studentId(), body.roomId(), body.bedNo(), body.reason()));
    }

    @PostMapping("/{id}/check-out")
    public Result<?> checkOut(@PathVariable long id, @Valid @RequestBody Checkout body) {
        var actor = actor();
        return Result.success(commands().checkOut(actor, id, body.reason()));
    }

    @PostMapping("/{id}/transfer")
    public Result<?> transfer(@PathVariable long id, @Valid @RequestBody Transfer body) {
        var actor = actor();
        return Result.success(commands().transfer(actor, id, body.roomId(), body.bedNo(), body.reason()));
    }

    private AccommodationAccess.Actor actor() {
        var user = require(access).currentActor();
        if (user == null) throw new BusinessException(UNAUTHORIZED, "请先登录");
        return user;
    }

    private AccommodationQueries queries() {
        return new AccommodationQueries(new AccommodationRepository(require(jdbc)));
    }

    private AccommodationCommands commands() {
        var transaction = new TransactionTemplate(require(manager));
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        return new AccommodationCommands(new AccommodationRepository(require(jdbc)), require(dependencies), transaction);
    }

    private static <T> T require(ObjectProvider<T> provider) {
        var component = provider.getIfAvailable();
        if (component == null) throw new BusinessException(SERVICE_UNAVAILABLE, "住宿模块依赖尚未接入");
        return component;
    }

    public record CheckIn(@Positive long studentId, @Positive long roomId,
                          @Min(1) @Max(16) int bedNo, @NotBlank @Size(max = 255) String reason) {}
    public record Checkout(@NotBlank @Size(max = 255) String reason) {}
    public record Transfer(@Positive long roomId, @Min(1) @Max(16) int bedNo,
                           @NotBlank @Size(max = 255) String reason) {}
}
