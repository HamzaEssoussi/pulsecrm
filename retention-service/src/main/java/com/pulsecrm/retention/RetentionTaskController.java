package com.pulsecrm.retention;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api")
public class RetentionTaskController {
    public record CreateTaskRequest(
            @NotNull @Min(1) Long customerId,
            @NotBlank String customerName,
            String agentName,
            String agentEmail,
            @Min(0) @Max(100) int score,
            @NotBlank String message,
            @NotNull RetentionStrategy strategy) {}

    public record TaskStatusRequest(@NotNull TaskStatus status, @Min(0) @Max(100) Integer scoreAfter) {}

    private final RetentionTaskService service;

    public RetentionTaskController(RetentionTaskService service) {
        this.service = service;
    }

    @PostMapping("/tasks")
    @ResponseStatus(HttpStatus.CREATED)
    public RetentionTask create(@Valid @RequestBody CreateTaskRequest request) {
        return service.createIfHighRisk(new RetentionTaskService.CreateTask(
                request.customerId(), request.customerName(), request.agentName(),
                request.agentEmail(), request.score(), request.message(), request.strategy()));
    }

    @PostMapping("/admin/tasks")
    @ResponseStatus(HttpStatus.CREATED)
    public RetentionTask createAdmin(@Valid @RequestBody CreateTaskRequest request) {
        return create(request);
    }

    @GetMapping("/admin/tasks")
    public List<RetentionTask> listAdmin(@RequestParam(required = false) TaskStatus status) {
        return service.list(status);
    }

    @PatchMapping("/admin/tasks/{id}")
    public RetentionTask updateAdmin(@PathVariable Long id, @Valid @RequestBody TaskStatusRequest request) {
        return update(id, request);
    }

    @GetMapping("/tasks")
    public List<RetentionTask> list(@RequestParam(required = false) TaskStatus status) {
        return service.list(status);
    }

    @PatchMapping("/tasks/{id}")
    public RetentionTask update(@PathVariable Long id, @Valid @RequestBody TaskStatusRequest request) {
        return service.updateStatus(id, request.status(), request.scoreAfter());
    }

    @GetMapping("/customers/{customerId}/tasks")
    public List<RetentionTask> forCustomer(@PathVariable @Min(1) Long customerId) {
        return service.forCustomer(customerId);
    }
}
