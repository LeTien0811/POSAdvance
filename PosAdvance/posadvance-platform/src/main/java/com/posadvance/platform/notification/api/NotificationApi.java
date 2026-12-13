package com.posadvance.platform.notification.api;

import com.posadvance.platform.notification.api.MailContracts.TemplateKey;

/** Internal only: no HTTP recipient, URL, template or permission bypass. */
public interface NotificationApi {
    enum SourceKind {
        MERCHANT_INVITATION, STORE_INVITATION, GROUP_INVITATION, APPROVAL, WORKING_PROGRESS, WORKING_RENEWAL
    }

    enum RecipientKind {
        INVITEE, REQUESTER, APPROVER, MEMBER
    }

    record SourceReference(
            SourceKind kind,
            String id,
            String revision) {
    }

    record RecipientReference(RecipientKind kind, String id) {
    }

    record SendMailCommand(
            SourceReference source,
            RecipientReference recipient,
            TemplateKey template,
            String merchantId,
            String storeId,
            String groupId) {
        public SendMailCommand(SourceReference source, RecipientReference recipient, TemplateKey template,
                String merchantId, String storeId) {
            this(source, recipient, template, merchantId, storeId, null);
        }
    }

    void withdrawSource(SourceKind kind, String sourceId);

    /** Kết quả rút thư theo DEC-01 để nguồn quyết định correction/reconcile. */
    record WithdrawalOutcome(int queuedCancelled, int sentUnrecalled, int recallPending, int unknown) {
    }

    WithdrawalOutcome withdrawSourceOutcome(SourceKind kind, String sourceId);

    String enqueue(SendMailCommand command);

    /** Kiểm tra không có lần gửi đang xử lý hoặc chưa rõ kết quả trước khi phát hành lại. */
    void requireSafeReissue(SourceKind kind, String sourceId, String revision);
}
