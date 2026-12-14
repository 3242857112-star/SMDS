package com.dormitory.modules.building;

import com.dormitory.common.page.PageRequest;
import com.dormitory.response.Result;
import java.util.List;
import com.dormitory.modules.room.RoomInput;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("db | prod")
@RequestMapping("/api/buildings")
class BuildingController {
    private final BuildingService service;

    BuildingController(BuildingService service) { this.service = service; }

    record Request(@NotBlank @Size(max = 32) String code,
                   @NotBlank @Size(max = 80) String name,
                   @NotBlank @Size(max = 255) String address, @NotBlank String managerId) {}

    record Create(@NotNull @Valid Request building, @Size(max = 100) List<@NotNull @Valid RoomInput> rooms) {}

    @GetMapping
    Result<?> list(@ModelAttribute PageRequest request, @RequestParam(required = false) String code) {
        return Result.success(service.list(request, code));
    }



    @GetMapping("/{id}")
    Result<?> detail(@PathVariable String id) { return Result.success(service.detail(id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    Result<?> create(@Valid @RequestBody Create request) {
        return Result.created(service.create(request));
    }

    @PutMapping("/{id}")
    Result<?> update(@PathVariable String id, @Valid @RequestBody Request request) {
        return Result.success(service.update(id, request));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable String id) { service.delete(id); }

    @PostMapping("/{id}/disable")
    Result<?> disable(@PathVariable String id) { return Result.success(service.disable(id)); }
}
