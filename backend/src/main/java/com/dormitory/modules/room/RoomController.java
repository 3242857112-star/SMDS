package com.dormitory.modules.room;

import com.dormitory.common.page.PageRequest;
import com.dormitory.response.Result;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("db | prod")
@RequestMapping("/api/rooms")
class RoomController {
    private final RoomService service;

    RoomController(RoomService service) { this.service = service; }

    record Create(@NotBlank String buildingId, @NotNull @Valid RoomInput room) {}
    record Status(@NotNull @Pattern(regexp = "AVAILABLE|MAINTENANCE|DISABLED") String status) {}

    @GetMapping
    Result<?> list(@ModelAttribute PageRequest request, @RequestParam(required = false) String buildingId) {
        return Result.success(service.list(request, buildingId));
    }

    @GetMapping("/{id}")
    Result<?> detail(@PathVariable String id) { return Result.success(service.detail(id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    Result<?> create(@Valid @RequestBody Create request) { return Result.created(service.create(request)); }

    @PutMapping("/{id}")
    Result<?> update(@PathVariable String id, @Valid @RequestBody RoomInput input) {
        return Result.success(service.update(id, input));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable String id) { service.changeStatus(id, "DISABLED"); }

    @PostMapping("/{id}/status")
    Result<?> status(@PathVariable String id, @Valid @RequestBody Status request) {
        return Result.success(service.changeStatus(id, request.status()));
    }
}
