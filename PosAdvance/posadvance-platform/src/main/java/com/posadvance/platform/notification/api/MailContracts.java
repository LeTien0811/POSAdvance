package com.posadvance.platform.notification.api;
import jakarta.validation.constraints.*;
import java.util.Map;
/** Structured plain-text editor fields; no HTML/expression execution or client verification URL. */
public final class MailContracts {
    private MailContracts() {}
    public enum TemplateKey { MERCHANT_INVITATION, STORE_INVITATION, GROUP_INVITATION, APPROVAL_REQUEST, APPROVAL_RESULT, APPROVAL_REJECTED, ROLE_CHANGE_APPLIED, MEMBERSHIP_ASSIGNMENT_APPLIED, WORKING_PROGRESS, WORKING_MANAGER_DIGEST, WORKING_RENEWAL_SIGNATURE, WORKING_RENEWAL_CANCELLED, GENERAL_NOTIFICATION }
    public record Editor(@NotBlank @Size(max=200) String subject,@NotBlank @Size(max=240) String heading,
        @NotBlank @Size(max=8000) String body,@Pattern(regexp="#[0-9A-Fa-f]{6}") String brandColor,
        @Size(max=100) String ctaLabel,@Size(max=1000) String footer,@NotBlank String layout) {}
    public record Clone(@NotNull TemplateKey key,@NotBlank String sourceVersionId,String storeId,@NotBlank String locale,@NotBlank @Size(max=120) String idempotencyKey) {}
    public record NewDraft(@NotNull @jakarta.validation.Valid Editor config,@NotNull Long expectedVersion) {}
    public record Publish(@NotBlank String draftId,@NotNull Long expectedVersion) {}
    public record Pin(String versionId,String layout,long layoutVersion) {}
    public record Rendered(String subject,String html,String plainText) {
        @Override public String toString() {return "RenderedMail[redacted]";}
    }
    public record TemplateView(String templateId,String merchantId,String storeId,TemplateKey key,String locale,Long version,String activeVersionId,boolean retired) {}
    public record VersionView(String versionId,String templateId,long sequence,Editor config,String status,String createdBy,java.time.Instant createdAt) {}
    public record Preview(@NotNull @jakarta.validation.Valid Editor config,@NotNull TemplateKey key) {}
}
