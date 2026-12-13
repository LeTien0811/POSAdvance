package com.posadvance.platform.workflow.internal;
public final class PendingApprovalException extends RuntimeException {
    final String requestId;final String status;
    PendingApprovalException(String id,String status) {super("APPROVAL_PENDING");this.requestId=id;this.status=status;}

    public String requestId() { return requestId; }
    public String status() { return status; }
}
