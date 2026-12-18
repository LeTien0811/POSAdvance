package com.posadvance.platform.merchant.internal.service;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.time.DateTimeException;
import java.time.ZoneId;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.utils.CleanNewEntityUtils;
import com.posadvance.platform.merchant.api.dto.CreateMerchantRequest;
import com.posadvance.platform.merchant.api.dto.MerchantDuplicateView;
import com.posadvance.platform.merchant.api.dto.MerchantStatus;
import com.posadvance.platform.merchant.api.dto.MerchantSummaryDto;
import com.posadvance.platform.merchant.internal.utils.MerchantUtils;
import com.posadvance.platform.merchant.api.dto.UpdateMerchantRequest;
import com.posadvance.platform.merchant.api.merchant.MerchantWriteApi;
import com.posadvance.platform.merchant.internal.entity.Merchant;
import com.posadvance.platform.merchant.internal.repository.MerchantRepository;

import jakarta.transaction.Transactional;
import lombok.AllArgsConstructor;
import com.posadvance.platform.common.security.SecurityUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
@AllArgsConstructor
public class MerchantWriteApiImpl implements MerchantWriteApi {

        private static final Object BOOTSTRAP_MERCHANTS = MerchantWriteApiImpl.class;

        private final MerchantRepository merchantRepository;

        private String requireTimeZone(String value) {
                if (value == null || value.isBlank() || value.trim().length() > 64) {
                        throw new BusinessException("MERCHANT_TIME_ZONE_REQUIRED", HttpStatus.BAD_REQUEST);
                }
                try {
                        return ZoneId.of(value.trim()).getId();
                } catch (DateTimeException ex) {
                        throw new BusinessException("MERCHANT_TIME_ZONE_INVALID", HttpStatus.BAD_REQUEST);
                }
        }

        @Transactional
        public MerchantSummaryDto createMerchant(CreateMerchantRequest request) {
                if (request == null) {
                        throw new BusinessException("", HttpStatus.BAD_REQUEST);
                }

                String timeZoneId = requireTimeZone(request.getTimeZoneId());

                if (isNullOrBlank(request.getLegalName())
                                || isNullOrBlank(request.getDisplayName())
                                || isNullOrBlank(request.getRepresentativeName())) {
                        throw new BusinessException("DATA_IS_NULL", HttpStatus.BAD_REQUEST);
                }

                String legalName = request.getLegalName().trim().toLowerCase(Locale.ROOT);

                List<MerchantDuplicateView> duplicates = merchantRepository.existsDuplicate(legalName);

                for (MerchantDuplicateView dup : duplicates) {

                        if (dup.legalName() != null
                                        && legalName.equals(dup.legalName().trim().toLowerCase(Locale.ROOT))) {
                                throw new BusinessException("LEGAL_NAME_ALREADY_EXISTS", HttpStatus.CONFLICT);
                        }

                }

                Merchant operator = Merchant.builder()
                                .displayName(CleanNewEntityUtils.cleanField(request
                                                .getDisplayName()))
                                .legalName(CleanNewEntityUtils.cleanField(request
                                                .getLegalName()))
                                .legalAddress(CleanNewEntityUtils.cleanField(request
                                                .getLegalAddress()))
                                .representativeName(CleanNewEntityUtils.cleanField(request
                                                .getRepresentativeName()))
                                .taxCode(CleanNewEntityUtils.cleanField(request
                                                .getTaxCode()))
                                .email(CleanNewEntityUtils.cleanField(request
                                                .getEmail()))
                                .phone(CleanNewEntityUtils.cleanField(request
                                                .getPhone()))
                                .timeZoneId(timeZoneId)
                                .status(MerchantStatus.ACTIVE.name())
                                .build();
                Merchant saved = merchantRepository.save(operator);
                rememberBootstrapMerchant(saved.getMerchantId());
                return MerchantUtils.mapMerchantSummaryDto(saved);
        }

        private void rememberBootstrapMerchant(String merchantId) {
                if (!TransactionSynchronizationManager.isActualTransactionActive()
                                || !TransactionSynchronizationManager.isSynchronizationActive()) {
                        throw new BusinessException("MERCHANT_BOOTSTRAP_TRANSACTION_REQUIRED", HttpStatus.CONFLICT);
                }
                SecurityUtils.requireVerifiedEmail();
                String subject = SecurityUtils.requireAuthenticatedJwt().getSubject();
                if (subject == null || subject.isBlank()) {
                        throw new BusinessException("OWNER_IDENTITY_REQUIRED", HttpStatus.FORBIDDEN);
                }
                @SuppressWarnings("unchecked")
                Map<String, String> created = (Map<String, String>) TransactionSynchronizationManager
                                .getResource(BOOTSTRAP_MERCHANTS);
                if (created == null) {
                        created = new HashMap<>();
                        Map<String, String> transactionMerchants = created;
                        TransactionSynchronizationManager.bindResource(BOOTSTRAP_MERCHANTS, created);
                        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                                @Override
                                public void suspend() {
                                        if (TransactionSynchronizationManager
                                                        .getResource(BOOTSTRAP_MERCHANTS) == transactionMerchants)
                                                TransactionSynchronizationManager.unbindResource(BOOTSTRAP_MERCHANTS);
                                }

                                @Override
                                public void resume() {
                                        TransactionSynchronizationManager.bindResource(BOOTSTRAP_MERCHANTS,
                                                        transactionMerchants);
                                }

                                @Override
                                public void afterCompletion(int status) {
                                        if (TransactionSynchronizationManager
                                                        .getResource(BOOTSTRAP_MERCHANTS) == transactionMerchants)
                                                TransactionSynchronizationManager.unbindResource(BOOTSTRAP_MERCHANTS);
                                }
                        });
                }
                created.put(merchantId, subject);
        }

        @Override
        public void requireCreatedForBootstrap(String merchantId, String subject) {
                Object resource = TransactionSynchronizationManager.getResource(BOOTSTRAP_MERCHANTS);
                if (!TransactionSynchronizationManager.isActualTransactionActive()
                                || !(resource instanceof java.util.Map<?, ?> created)
                                || merchantId == null || subject == null || !subject.equals(created.get(merchantId))) {
                        throw new BusinessException("MERCHANT_BOOTSTRAP_SCOPE_DENIED", HttpStatus.FORBIDDEN);
                }
        }

        @Transactional
        public MerchantSummaryDto updateMerchant(String merchantId, UpdateMerchantRequest request) {

                // Caller (MerchantWriteController) enforces permission + branch scope and
                // lockWrite; here we lock the row and fail closed for a suspended Merchant
                // so an internal caller cannot mutate under DEC-02 suspension.
                if (merchantId == null || merchantId.trim().isEmpty() || request == null) {
                        throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
                }

                Merchant update = merchantRepository.lockForAuthorization(merchantId)
                                .orElseThrow(() -> new BusinessException("MERCHANT_NOT_FOUND", HttpStatus.FORBIDDEN));
                if (!MerchantStatus.ACTIVE.name().equals(update.getStatus())) {
                        throw new BusinessException("MERCHANT_INACTIVE", HttpStatus.FORBIDDEN);
                }

                update.setDisplayName(CleanNewEntityUtils.checkFieldUpdate(request.getDisplayName(),
                                update.getDisplayName()));

                update.setLegalName(
                                CleanNewEntityUtils.checkFieldUpdate(request.getLegalName(), update.getLegalName()));

                update.setTaxCode(CleanNewEntityUtils.checkFieldUpdate(request.getTaxCode(), update.getTaxCode()));

                update.setBusinessRegistrationNo(
                                CleanNewEntityUtils.checkFieldUpdate(request.getBusinessRegistrationNo(),
                                                update.getBusinessRegistrationNo()));

                update.setLegalAddress(
                                CleanNewEntityUtils.checkFieldUpdate(request.getLegalAddress(),
                                                update.getLegalAddress()));

                update.setRepresentativeName(
                                CleanNewEntityUtils.checkFieldUpdate(request.getRepresentativeName(),
                                                update.getRepresentativeName()));

                update.setPhone(CleanNewEntityUtils.checkFieldUpdate(request.getPhone(), update.getPhone()));

                update.setEmail(CleanNewEntityUtils.checkFieldUpdate(request.getEmail(), update.getEmail()));

                return MerchantUtils.mapMerchantSummaryDto(update);
        }

        private boolean isNullOrBlank(String value) {
                return value == null || value.isBlank();
        }
}
