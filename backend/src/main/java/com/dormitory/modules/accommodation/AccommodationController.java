package com.dormitory.modules.accommodation;

import com.dormitory.common.ApiIds;
import com.dormitory.common.page.PageRequest;
import com.dormitory.response.Result;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

import jakarta.validation.constraints.Size;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;

import org.springframework.web.bind.annotation.*;


@RestController
@Profile("db | prod")
@RequestMapping("/api/accommodations")
public class AccommodationController {
    private final AccommodationAccess access;
    private final AccommodationQueries queries;
    private final AccommodationCommands commands;

    AccommodationController(AccommodationAccess access, AccommodationQueries queries, AccommodationCommands commands) {
        this.access = access;
        this.queries = queries;
        this.commands = commands;
    }
    @GetMapping
    public Result<?> list(@ModelAttribute PageRequest page, @RequestParam(required = false) String studentId,
                   @RequestParam(required = false) String buildingId,
                   @RequestParam(required = false) com.dormitory.modules.accommodation.domain.Accommodation.Status status) {
        var actor = access.currentActor();
        return Result.success(queries.list(actor, page, new AccommodationMapper.Filter(studentId == null ? null : ApiIds.parse(studentId),
                buildingId == null ? null : ApiIds.parse(buildingId), status)));
    }

    @GetMapping("/{id}")
    public Result<?> detail(@PathVariable String id) {
        var actor = access.currentActor();
        return Result.success(AccommodationView.from(queries.detail(actor, ApiIds.parse(id))));
    }

    @GetMapping("/{id}/logs")
    public Result<?> logs(@PathVariable String id) {
        var actor = access.currentActor();
        return Result.success(queries.logs(actor, ApiIds.parse(id)).stream().map(AccommodationView.Log::from).toList());
    }

    @PostMapping("/check-in")
    @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public Result<?> checkIn(@Valid @RequestBody CheckIn body) {
        var actor = access.currentActor();
        return Result.created(AccommodationView.from(commands.checkIn(actor, ApiIds.parse(body.studentId()),
                ApiIds.parse(body.roomId()), body.bedNo(), body.reason())));
    }

    @PostMapping("/{id}/check-out")
    public Result<?> checkOut(@PathVariable String id, @Valid @RequestBody Checkout body) {
        var actor = access.currentActor();
        return Result.success(AccommodationView.from(commands.checkOut(actor, ApiIds.parse(id), body.reason())));
    }

    @PostMapping("/{id}/transfer")
    public Result<?> transfer(@PathVariable String id, @Valid @RequestBody Transfer body) {
        var actor = access.currentActor();
        return Result.success(AccommodationView.from(commands.transfer(actor, ApiIds.parse(id),
                ApiIds.parse(body.roomId()), body.bedNo(), body.reason())));
    }

    @PatchMapping("/{id}")
    public Result<?> update(@PathVariable String id, @Valid @RequestBody Transfer body) {
        return transfer(id, body);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id, @Valid @RequestBody Checkout body) {
        commands.checkOut(access.currentActor(), ApiIds.parse(id), body.reason());
    }

    public record CheckIn(@NotBlank String studentId, @NotBlank String roomId,
                          @Min(1) @Max(16) int bedNo, @NotBlank @Size(max = 255) String reason) {}
    public record Checkout(@NotBlank @Size(max = 255) String reason) {}
    public record Transfer(@NotBlank String roomId, @Min(1) @Max(16) int bedNo,
                           @NotBlank @Size(max = 255) String reason) {}
}
