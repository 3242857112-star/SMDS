package com.dormitory.modules.visitor;

import com.dormitory.response.Result;
import com.dormitory.modules.visitor.VisitorApi.*;
import jakarta.validation.Valid;
import org.springframework.context.annotation.Profile;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

/** Activation is reserved for the reviewed common authentication composition. */
@RestController
@Profile("db | prod")
@RequestMapping("/api/visitors")
public class VisitorController {
    private final VisitorService service;
    private final VisitorPorts ports;

    public VisitorController(VisitorService service, VisitorPorts ports) {
        this.service = service;
        this.ports = ports;
    }

    @PostMapping
    public ResponseEntity<Result<VisitorVO>> register(@Valid @RequestBody Create input) {
        var data = service.register(input);
        return ResponseEntity.status(HttpStatus.CREATED).body(Result.created(data));
    }

    @GetMapping public Result<VisitorPageVO> list(@ModelAttribute Query query) {
        return Result.success(service.list(query));
    }

    @GetMapping("/{id}") public Result<VisitorDetailVO> detail(@PathVariable String id) {
        return Result.success(service.detail(ports.parseId(id)));
    }

    @PutMapping("/{id}")
    public Result<VisitorVO> update(@PathVariable String id, @Valid @RequestBody Update input) {
        return Result.success(service.update(ports.parseId(id), input));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id, @Valid @RequestBody Cancel input) {
        service.cancel(ports.parseId(id), input);
    }

    @PostMapping("/{id}/check-in") public Result<VisitorVO> enter(@PathVariable String id, @Valid @RequestBody Action input) {
        return Result.success(service.enter(ports.parseId(id),input));
    }

    @PostMapping("/{id}/check-out") public Result<VisitorVO> leave(@PathVariable String id, @Valid @RequestBody Action input) {
        return Result.success(service.leave(ports.parseId(id),input));
    }

    @PostMapping("/{id}/cancel") public Result<VisitorVO> cancel(@PathVariable String id, @Valid @RequestBody Cancel input) {
        return Result.success(service.cancel(ports.parseId(id),input));
    }
}
