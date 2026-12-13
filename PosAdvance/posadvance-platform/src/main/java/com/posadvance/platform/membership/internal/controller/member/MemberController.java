package com.posadvance.platform.membership.internal.controller.member;

import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.common.ratelimit.RateLimit;
import com.posadvance.platform.membership.api.dto.MembershipDto;
import com.posadvance.platform.membership.api.dto.MemberWorkHistory;
import com.posadvance.platform.membership.api.dto.WorkTermResponse;
import com.posadvance.platform.membership.api.dto.memberRole.MemberHistoricalRole;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.PathVariable;
import com.posadvance.platform.membership.api.membership.MemberQueryApi;
import com.posadvance.platform.membership.api.membership.MemberWriteApi;
import com.posadvance.platform.membership.internal.dto.session.MerchantSessionResponse;
import com.posadvance.platform.membership.internal.service.onboarding.MemberOnboardingService;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/memberships/me")
@RequiredArgsConstructor
public class MemberController {
    private final MemberQueryApi members;
    private final MemberWriteApi memberWriter;
    private final MemberOnboardingService onboarding;

    private Jwt verifiedJwt() {
        Jwt jwt = SecurityUtils.requireAuthenticatedJwt();
        if (jwt.getSubject() == null || jwt.getSubject().isBlank()) {
            throw new BusinessException("OWNER_IDENTITY_REQUIRED", HttpStatus.UNAUTHORIZED);
        }
        SecurityUtils.requireVerifiedEmail();
        return jwt;
    }

    @GetMapping
    public ApiResponse<MembershipDto> getCurrentMember() {
        Jwt jwt = verifiedJwt();
        MembershipDto member = members.findBySubject(jwt.getSubject())
                .orElseThrow(() -> new BusinessException("MEMBERSHIP_NOT_FOUND", HttpStatus.NOT_FOUND));
        return ApiResponse.ok(member);
    }

    @GetMapping("/work-history/merchants")
    public Page<MemberWorkHistory> merchantWorkHistory(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return members.ownMerchantWorkHistory(PageRequest.of(Math.max(page, 0), Math.max(1, Math.min(size, 100))));
    }

    @GetMapping("/work-history/stores")
    public Page<MemberWorkHistory> storeWorkHistory(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return members.ownStoreWorkHistory(PageRequest.of(Math.max(page, 0), Math.max(1, Math.min(size, 100))));
    }

    @GetMapping("/work-history/{domain}/{assignmentId}/roles")
    public List<MemberHistoricalRole> workRoles(@PathVariable String domain, @PathVariable String assignmentId) {
        return members.ownWorkRoles(domain, assignmentId);
    }

    @GetMapping("/work-history/{domain}/{assignmentId}/terms")
    public List<WorkTermResponse> workTerms(@PathVariable String domain, @PathVariable String assignmentId) {
        return members.ownWorkTerms(domain, assignmentId);
    }

    @GetMapping("/session")
    @RateLimit(value = "merchant-onboarding", limit = 10, period = 60)
    public ResponseEntity<MerchantSessionResponse> getCurrentSession() {
        return ResponseEntity.ok(onboarding.currentSession());
    }

    @PostMapping("/sync")
    @Transactional
    public ApiResponse<MembershipDto> syncCurrentMember() {
        Jwt jwt = verifiedJwt();
        String membershipId = memberWriter.resolveVerifiedIdentity(jwt.getSubject());

        MembershipDto member = members.findById(membershipId)
                .orElseThrow(() -> new BusinessException("MEMBERSHIP_NOT_FOUND", HttpStatus.CONFLICT));
        return ApiResponse.ok(member);
    }
}
