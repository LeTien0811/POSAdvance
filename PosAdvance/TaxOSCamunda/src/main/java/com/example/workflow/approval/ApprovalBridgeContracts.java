package com.example.workflow.approval;
/** Explicit wire mirror; no dependency on Core internal entities. */
final class ApprovalBridgeContracts {
    record Dispatch(String deliveryId,String leaseToken,String requestId,String kind,boolean reconcileOnly,long definitionKey,Long processInstanceKey,Long userTaskKey,String decisionRef,String decision,String assignee){}
    record Witness(String deliveryId,String leaseToken,String witnessId,String requestId,String outcome,long definitionKey,Long processInstanceKey,Long userTaskKey,String elementId,String taskState,String decisionRef,String decision,String assignee){}
    record Apply(String requestId,long processInstanceKey,long definitionKey,long jobKey,String elementId,String decisionRef){}
    record Result(String requestId,String status){}
}
