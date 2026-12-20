package com.posadvance.platform.order.internal.salesreturn.service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.order.internal.salesreturn.entity.ReturnEvidence;
import com.posadvance.platform.order.internal.salesreturn.repository.*;
import com.posadvance.platform.order.internal.salesreturn.dto.response.ReturnEvidenceResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.*;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import java.security.*;
import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class ReturnEvidenceService {
    private final ReturnAccessPolicy access;
    private final ReturnCaseRepository cases;
    private final ReturnEvidenceRepository evidence;
    private final SalesReturnService returns;
    private final ObjectProvider<ReturnEvidenceStorage> storages;

    @Transactional
    public ReturnEvidenceResponse upload(UUID caseId, UUID itemId, MultipartFile file) {
        access.actor();
        var c = cases.findByIdWithLock(caseId).orElseThrow(ReturnAccessPolicy::denied);
        var actor = access.require(c.getMerchantId(), c.getStoreId(), caseId.toString(), "SALES_RETURN_REQUEST_CREATE");
        if (ReturnWorkflow.frozen(c)) throw SalesReturnService.conflict("RETURN_EVIDENCE_FROZEN");
        if (itemId != null) {
            var line = SalesReturnService.item(c, itemId);
            if (!List.of("PENDING", "PRELIMINARY").contains(line.getDispositionStatus())) throw SalesReturnService.conflict("RETURN_ITEM_EVIDENCE_FROZEN");
        }
        if (!TransactionSynchronizationManager.isActualTransactionActive() || !TransactionSynchronizationManager.isSynchronizationActive()) throw new IllegalStateException("Evidence upload requires a managed write transaction");
        if (file == null || file.isEmpty() || file.getSize() > SandboxReturnEvidenceStorage.MAX_BYTES) throw SalesReturnService.bad("INVALID_EVIDENCE_SIZE");
        String mime = file.getContentType();
        if (!"image/png".equals(mime) && !"image/jpeg".equals(mime)) throw SalesReturnService.bad("UNSUPPORTED_EVIDENCE_MIME");
        final byte[] bytes;
        try (var input = file.getInputStream()) { bytes = input.readNBytes(SandboxReturnEvidenceStorage.MAX_BYTES + 1); }
        catch (IOException ex) { throw SalesReturnService.bad("EVIDENCE_READ_FAILED"); }
        byte[] pngMagic = {(byte)137,80,78,71,13,10,26,10};
        boolean png = bytes.length >= 8 && java.util.Arrays.equals(java.util.Arrays.copyOf(bytes,8),pngMagic);
        boolean jpeg = bytes.length >= 3 && (bytes[0]&255)==255 && (bytes[1]&255)==216 && (bytes[2]&255)==255;
        if (("image/png".equals(mime) && !png) || ("image/jpeg".equals(mime) && !jpeg)) throw SalesReturnService.bad("EVIDENCE_MIME_CONTENT_MISMATCH");
        var storage = storage();
        var blob = storage.put(bytes);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    try { storage.discardNew(blob.key()); }
                    catch (RuntimeException ex) { log.error("New evidence orphan requires operator cleanup; key={}", blob.key()); }
                }
            }
        });
        var row = ReturnEvidence.builder().id(UUID.randomUUID()).returnCaseId(caseId).returnCaseItemId(itemId)
                .evidenceType("IMAGE").fileUrl("managed-evidence").storageKey(blob.key()).fileSize((long)blob.bytes().length)
                .contentType("image/png").fileHash(blob.sha256()).uploadedBy(actor.membershipId()).uploadedAt(LocalDateTime.now()).build();
        evidence.saveAndFlush(row);
        return returns.mapToResponse(c).getEvidences().stream().filter(e -> e.getId().equals(row.getId())).findFirst()
                .orElseThrow(() -> new IllegalStateException("Persisted evidence missing from response"));
    }
    @Transactional(readOnly = true)
    public byte[] download(UUID caseId, UUID evidenceId) {
        access.actor();
        var c = cases.findById(caseId).orElseThrow(ReturnAccessPolicy::denied);
        access.read(c.getMerchantId(), c.getStoreId(), caseId.toString());
        var row = evidence.findById(evidenceId).filter(e -> caseId.equals(e.getReturnCaseId())).orElseThrow(ReturnAccessPolicy::denied);
        byte[] bytes = storage().read(row.getStorageKey());
        try {
            if (row.getFileSize() == null || bytes.length != row.getFileSize() || !HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)).equals(row.getFileHash())) throw new BusinessException("EVIDENCE_INTEGRITY_ERROR", HttpStatus.CONFLICT);
        } catch (NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
        return bytes;
    }
    private ReturnEvidenceStorage storage() {
        var result = storages.getIfAvailable();
        if (result == null) throw new BusinessException("RETURN_EVIDENCE_STORAGE_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
        return result;
    }
}
