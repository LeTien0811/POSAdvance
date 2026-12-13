package com.posadvance.platform.membership.internal.controller.member;

import com.posadvance.platform.common.ratelimit.RateLimit;
import com.posadvance.platform.membership.api.membership.MemberWriteApi;
import com.posadvance.platform.membership.internal.dto.session.MerchantSessionResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/")
@RequiredArgsConstructor
public class MemberOnboardingController {
    private final MemberWriteApi members;
    private final MemberController memberController;

    @GetMapping("/me")
    public ResponseEntity<MerchantSessionResponse> getMe() {
        return memberController.getCurrentSession();
    }

    @PostMapping("/email-verification/resend")
    @RateLimit(value = "email-verification", limit = 5, period = 60)
    public ResponseEntity<Void> emailVerification() {
        members.emailVerification();
        return ResponseEntity.noContent().build();
    }
}
