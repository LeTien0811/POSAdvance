package com.posadvance.platform.membership.internal.dto.invitation;
import jakarta.validation.constraints.*;
public record InvitationTokenRequest(@NotBlank @Size(max=512) String token) {}
