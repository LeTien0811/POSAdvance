package com.posadvance.platform.workflow.internal;

import com.posadvance.platform.workflow.internal.persistence.ApprovalRequest;
/** Private execution evidence; never selected via HTTP, header, role label or client boolean. */
final class ApprovalExecutionScope {
    static final ThreadLocal<ApprovalRequest> CURRENT=new ThreadLocal<>();
    static final ThreadLocal<Boolean> REPLAY_ENTRY=ThreadLocal.withInitial(()->false);
    private ApprovalExecutionScope() {}
}
