package com.posadvance.platform.workflow.internal.web;

import com.posadvance.platform.workflow.internal.WorkflowApprovedExecutor;
import com.posadvance.platform.workflow.internal.WorkflowBridgeDelivery;
import com.posadvance.platform.workflow.internal.WorkflowLifecycle;
import com.posadvance.platform.workflow.internal.WorkflowMachineGuard;
import com.posadvance.platform.workflow.api.WorkflowBridgeContracts.*;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.List;
@RestController @RequestMapping("/api/internal/workflow") @RequiredArgsConstructor
class WorkflowBridgeController {
    private final WorkflowLifecycle lifecycle;private final WorkflowMachineGuard machine;private final WorkflowBridgeDelivery delivery;private final WorkflowApprovedExecutor executor;
    @PostMapping("/dispatch/claim") public List<Dispatch> claim(){machine.require();return delivery.claim();}
    @PostMapping("/witness") public Result witness(@RequestBody Witness proof){machine.require();return delivery.witness(proof);}
    @PostMapping("/apply") public Result apply(@RequestBody Apply command){machine.require();try{return executor.apply(command);}catch(com.posadvance.platform.common.exception.BusinessException ex){
        // Executor proxy has rolled back before this separate local transaction records failure.
        // No source mutation is retried after a stale authorization/version decision.
        if(ex.getStatus().is4xxClientError() && !"WORKFLOW_CORRELATION_MISMATCH".equals(ex.getMessage()))lifecycle.failExecution(command.requestId(),"STALE","SOURCE_REVALIDATION_REJECTED");throw ex;
    }}
}
