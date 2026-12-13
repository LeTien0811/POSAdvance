package com.posadvance.platform.workflow.api;
import java.util.*;
/** Opaque correlation only. Tokens, proposed role payloads, email bodies and actor grants never enter engine variables. */
public final class WorkflowBridgeContracts {
    private WorkflowBridgeContracts() {}
    public record Dispatch(String deliveryId,String leaseToken,String requestId,String kind,boolean reconcileOnly,long definitionKey,Long processInstanceKey,Long userTaskKey,String decisionRef,String decision,String assignee) {}
    public record Witness(String deliveryId,String leaseToken,String witnessId,String requestId,String outcome,long definitionKey,Long processInstanceKey,Long userTaskKey,String elementId,String taskState,String decisionRef,String decision,String assignee) {}
    public record Apply(String requestId,long processInstanceKey,long definitionKey,long jobKey,String elementId,String decisionRef) {}
    public record Result(String requestId,String status) {}
    public record Decision(@jakarta.validation.constraints.NotNull Boolean approve,@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max=1000) String reason,@jakarta.validation.constraints.PositiveOrZero long version) {}
}
