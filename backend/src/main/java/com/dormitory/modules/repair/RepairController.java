package com.dormitory.modules.repair;

import java.util.List;
import com.dormitory.common.page.PageRequest;
import com.dormitory.response.Result;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("db | prod")
@RequestMapping("/api/repairs")
class RepairController {
    private final RepairService service;

    RepairController(RepairService service) { this.service = service; }

    record Create(@NotNull @Pattern(regexp = "WATER|ELECTRICITY|FURNITURE|OTHER") String category,
                  @NotBlank @Size(max = 100) String title, @NotBlank @Size(max = 2000) String description,
                  @Size(max = 5) List<@NotBlank @Size(max = 500) String> imageUrls) {}
    record Command(@NotNull @Min(0) @Max(4294967295L) Long version, @NotBlank @Size(max = 1000) String note) {}

    record Update(@NotNull @Min(0) @Max(4294967295L) Long version, @NotNull @Valid Create details) {}

    @GetMapping
    Result<?> list(@ModelAttribute PageRequest page, @RequestParam(required = false) RepairMapper.Status status) {
        return Result.success(service.list(page, status));
    }

    @GetMapping("/{id}")
    Result<?> detail(@PathVariable String id) { return Result.success(service.detail(id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    Result<?> create(@Valid @RequestBody Create input) { return Result.created(service.create(input)); }

    @PutMapping("/{id}")
    Result<?> update(@PathVariable String id, @Valid @RequestBody Update input) {
        return Result.success(service.update(id, input));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable String id, @Valid @RequestBody Command input) {
        service.apply(id, RepairService.Action.CANCEL, input);
    }

    @PostMapping("/{id}/actions/{action:start|resolve|confirm|reject|cancel}")
    Result<?> action(@PathVariable String id, @PathVariable String action, @Valid @RequestBody Command input) {
        return Result.success(service.apply(id, RepairService.Action.valueOf(action.toUpperCase(java.util.Locale.ROOT)), input));
    }
}
