package com.posadvance.platform.merchant.internal.excel;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.excel.ExcelTemplateApi;
import com.posadvance.platform.merchant.internal.entity.MerchantStoreAssignment;
import com.posadvance.platform.merchant.internal.repository.MerchantStoreAssignmentRepository;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;

/** F-04 mẫu Excel Merchant-scoped, checksum, usage idempotent (NOT_RUN). */
class ExcelTemplateServiceTest {
    private static String sha(byte[] b) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));
    }

    private ExcelTemplateService svc(List<ExcelTemplateVersionEntity> versions,
                                     List<ExcelTemplateUsageEntity> usages, String actorMerchant) {
        var versionRepo = mock(ExcelTemplateVersionRepository.class);
        when(versionRepo.findByMerchantIdAndKindOrderByRevisionDesc(anyString(), anyString()))
            .thenAnswer(i -> versions.stream().filter(v -> v.getMerchantId().equals(i.getArgument(0))
                && v.getKind().equals(i.getArgument(1))).toList());
        when(versionRepo.findById(any())).thenAnswer(i -> versions.stream()
            .filter(v -> v.getId().equals(i.getArgument(0))).findFirst());
        var usageRepo = mock(ExcelTemplateUsageRepository.class);
        when(usageRepo.save(any())).thenAnswer(i -> { usages.add(i.getArgument(0)); return i.getArgument(0); });
        when(usageRepo.findById(any())).thenAnswer(i -> usages.stream()
            .filter(u -> u.getId().equals(i.getArgument(0))).findFirst());
        when(usageRepo.findByIdAndMerchantIdAndStoreIdAndBusinessRef(any(), anyString(), anyString(), anyString()))
            .thenAnswer(i -> usages.stream().filter(u -> u.getId().equals(i.getArgument(0))
                && u.getMerchantId().equals(i.getArgument(1)) && u.getStoreId().equals(i.getArgument(2))
                && u.getBusinessRef().equals(i.getArgument(3))).findFirst());
        var assignments = mock(MerchantStoreAssignmentRepository.class);
        var assignment = new MerchantStoreAssignment();
        assignment.setMerchantId("m1"); assignment.setStoreId("s1"); assignment.setStatus("ACTIVE");
        when(assignments.findByStoreIdAndStatus("s1", "ACTIVE")).thenReturn(List.of(assignment));
        CurrentActorContextProvider actors = () -> new CurrentActorContext(
            "MERCHANT", "user-1", "mem-1", actorMerchant, "MERCHANT_OWNER");
        return new ExcelTemplateService(versionRepo, usageRepo, assignments, actors);
    }

    @Test void effectiveUsageRoundTripAndTenantIsolation() throws Exception {
        byte[] bytes = "template-bytes".getBytes();
        var version = ExcelTemplateVersionEntity.builder()
            .id(UUID.randomUUID()).familyId(UUID.randomUUID()).revision(1).merchantId("m1")
            .kind("SHIFT_CLOSE").storeIds(java.util.List.of("s1")).validFrom(Instant.now().minusSeconds(60)).filename("mau.xlsx").checksum(sha(bytes))
            .createdBy("owner").createdAt(Instant.now()).bytes(bytes).build();
        var usages = new ArrayList<ExcelTemplateUsageEntity>();
        var s = svc(List.of(version), usages, "m1");
        assertEquals(version.getId(), s.effective("s1", ExcelTemplateApi.Kind.SHIFT_CLOSE).id());
        byte[] exported = "exported".getBytes();
        var usage = new ExcelTemplateApi.Usage(UUID.randomUUID(), version.getId(), "m1", "s1",
            "shift-1", "hash", "user-1", Instant.now(), sha(exported), exported);
        s.recordUsage(usage); s.recordUsage(usage);
        assertEquals(1, usages.size());
        assertEquals("shift-1", s.usage(usage.id(), "s1", "shift-1").businessRef());
        var otherTenant = svc(List.of(version), usages, "m2");
        assertThrows(BusinessException.class,
            () -> otherTenant.effective("s1", ExcelTemplateApi.Kind.SHIFT_CLOSE));
    }

    @Test void notConfiguredIsHonest404() {
        var s = svc(List.of(), new ArrayList<>(), "m1");
        assertThrows(BusinessException.class,
            () -> s.effective("s1", ExcelTemplateApi.Kind.SHIFT_CLOSE));
    }
}
