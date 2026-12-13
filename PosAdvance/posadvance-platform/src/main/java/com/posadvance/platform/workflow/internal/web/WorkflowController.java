package com.posadvance.platform.workflow.internal.web;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.workflow.internal.WorkflowLifecycle;

import com.posadvance.platform.workflow.api.WorkflowBridgeContracts.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import lombok.RequiredArgsConstructor;
import java.util.*;

@RestController
@RequestMapping("/api/v1/approvals")
@RequiredArgsConstructor
class WorkflowController {
    private final WorkflowLifecycle lifecycle;

    @GetMapping("/inbox")
    public List<Map<String, Object>> inbox(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size, @RequestParam(required = false) String type) {
        if (page < 0 || size < 1 || size > 100)
            throw new BusinessException("INVALID_PAGE", org.springframework.http.HttpStatus.BAD_REQUEST);
        return lifecycle.inbox(page, size, type);
    }

    @PostMapping("/requests/{id}/claim")
    public Result claim(@PathVariable String id, @RequestParam long version) {
        return lifecycle.claim(id, version);
    }

    @PostMapping("/requests/{id}/decision")
    public ResponseEntity<Result> decide(@PathVariable String id,
            @jakarta.validation.Valid @RequestBody Decision decision) {
        var r = lifecycle.decide(id, decision);
        return ResponseEntity.status("STALE".equals(r.status()) ? 409 : 202).body(r);
    }

    @PostMapping("/requests/{id}/cancel")
    public Result cancel(@PathVariable String id, @RequestParam long version) {
        return lifecycle.cancel(id, version);
    }

    @PostMapping("/requests/{id}/retry-start")
    public Result retry(@PathVariable String id, @RequestParam long version) {
        return lifecycle.retryConfiguration(id, version);
    }

    @PostMapping("/requests/{id}/return-for-correction")
    public ResponseEntity<Result> returnForCorrection(@PathVariable String id,
            @jakarta.validation.Valid @RequestBody Decision decision) {
        var result = lifecycle.returnForCorrection(id, decision);
        return ResponseEntity.status("STALE".equals(result.status()) ? 409 : 202).body(result);
    }
}
