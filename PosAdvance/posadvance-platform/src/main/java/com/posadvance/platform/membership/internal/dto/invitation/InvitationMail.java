package com.posadvance.platform.membership.internal.dto.invitation;
/** Ephemeral transport command. Never log/serialize its link or rendered content into audit/engine variables. */
public record InvitationMail(String invitationId,String generation,String recipient,String firstName,String merchantName,String link,
    com.posadvance.platform.notification.api.MailContracts.Rendered rendered) {
    @Override public String toString() {return "InvitationMail[invitationId="+invitationId+",redacted]";}
}
