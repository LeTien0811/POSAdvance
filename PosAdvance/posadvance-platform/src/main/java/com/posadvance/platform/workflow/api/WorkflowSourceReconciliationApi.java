package com.posadvance.platform.workflow.api;

/** Reconciles a cancellation only when the registered source confirms its terminal state. */
public interface WorkflowSourceReconciliationApi {
    void withdrawSourceMail(String commandType, Object... arguments);

    void reconcileSourceWithdrawal(String commandType, Object... arguments);
}
