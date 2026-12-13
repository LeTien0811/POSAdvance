package com.posadvance.platform.document.internal.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.document.api.DocumentTemplateValidationApi;
import com.posadvance.platform.document.api.dto.DocumentTemplateDefinition;
import com.posadvance.platform.document.api.dto.DocumentTemplateDefinition.FieldType;
import com.posadvance.platform.document.internal.dto.TemplateAccess;
import com.posadvance.platform.document.internal.entity.DocumentAudit;
import com.posadvance.platform.document.internal.entity.DocumentTemplate;
import com.posadvance.platform.document.internal.entity.DocumentTemplateVersion;
import com.posadvance.platform.document.internal.enums.*;
import com.posadvance.platform.document.internal.repository.*;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Package-local domain operations. No transport entry point until authorization
 * is integrated.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class DocumentTemplateService {
    private static final String DOCX_CONTENT_TYPE = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";

    private final DocumentTemplateRepository templates;
    private final DocumentTemplateVersionRepository versions;
    private final DocumentFileRepository files;
    private final DocumentAuditRepository audits;
    private final DocumentTemplateValidationApi validator;
    private final ObjectMapper mapper;

    @Transactional
    public DocumentTemplate createTemplate(TemplateAccess access, String code, String name, String documentType,
            String accountingRegime) {
        requireAccess(access);
        var template = DocumentTemplate.builder()
                .templateId(UUID.randomUUID().toString())
                .code(required(code))
                .name(required(name))
                .documentType(required(documentType))
                .ownerScope(access.ownerScope())
                .ownerId(access.ownerId())
                .accountingRegime(optional(accountingRegime))
                .status(TemplateStatus.ACTIVE)
                .createdBy(access.membershipId())
                .createdAt(Instant.now())
                .build();

        templates.saveAndFlush(template);
        audit(access, AuditResource.TEMPLATE, template.getTemplateId(), "CREATE_TEMPLATE", template.getVersion());
        return template;
    }

    @Transactional
    public DocumentTemplate updateMetadata(TemplateAccess access, String templateId, long expectedVersion,
            String name, String accountingRegime) {
        var template = lockTemplate(access, templateId);
        checkVersion(template.getVersion(), expectedVersion);
        requireActive(template);
        String regime = optional(accountingRegime);
        if (!Objects.equals(regime, template.getAccountingRegime())
                && versions.findFirstByTemplateIdOrderByVersionNumberDesc(templateId).isPresent()) {
            throw conflict("DOCUMENT_REGIME_PINNED");
        }
        template.setName(required(name));
        template.setAccountingRegime(regime);
        template.setUpdatedAt(Instant.now());
        templates.flush();
        audit(access, AuditResource.TEMPLATE, templateId, "UPDATE_TEMPLATE", template.getVersion());
        return template;
    }

    @Transactional
    public DocumentTemplateVersion createDraft(TemplateAccess access, String templateId, String fileId,
            DocumentTemplateDefinition definition, Map<String, FieldType> allowedSourceFields,
            Map<String, String> placeholders, String legalReference) {
        var template = lockTemplate(access, templateId);
        requireActive(template);
        var file = files.findById(required(fileId))
                .filter(f -> f.getPurpose() == FilePurpose.TEMPLATE && f.getFormat() == FileFormat.DOCX)
                .filter(f -> f.getStatus() == FileStatus.READY && DOCX_CONTENT_TYPE.equals(f.getContentType()))
                .filter(f -> f.getDocumentId() == null
                        && f.getTemplateOwnerScope() == template.getOwnerScope()
                        && Objects.equals(f.getTemplateOwnerId(), template.getOwnerId()))
                .filter(f -> f.getSha256() != null && f.getSha256().matches("[0-9a-f]{64}")
                        && f.getByteSize() != null && f.getByteSize() > 0)
                .orElseThrow(() -> conflict("DOCUMENT_TEMPLATE_FILE_NOT_READY"));
        validator.validateDefinition(definition, allowedSourceFields, placeholders);

        // Khóa mẫu cha để hai lần tạo nháp song song không lấy cùng số phiên bản.
        int lastVersion = versions.findFirstByTemplateIdOrderByVersionNumberDesc(templateId)
                .map(DocumentTemplateVersion::getVersionNumber).orElse(0);
        var draft = DocumentTemplateVersion.builder()
                .versionId(UUID.randomUUID().toString())
                .templateId(templateId)
                .versionNumber(Math.incrementExact(lastVersion))
                .fileId(file.getFileId())
                .sha256(file.getSha256())
                .schema(mapper.valueToTree(definition.fields()))
                .mapping(mapper.valueToTree(definition.mappings()))
                .legalReference(legalReference)
                .approvalStatus(TemplateApprovalStatus.DRAFT)
                .createdAt(Instant.now())
                .createdBy(access.membershipId())
                .build();
        versions.saveAndFlush(draft);
        audit(access, AuditResource.TEMPLATE_VERSION, draft.getVersionId(), "CREATE_DRAFT", draft.getVersion());
        return draft;
    }

    @Transactional
    public DocumentTemplateVersion updateDraftMapping(TemplateAccess access, String templateId, String versionId,
            long expectedVersion, DocumentTemplateDefinition definition, Map<String, FieldType> allowedSourceFields,
            Map<String, String> placeholders) {
        requireActive(lockTemplate(access, templateId));
        var draft = versions.findByTemplateIdAndVersionId(templateId, versionId).orElseThrow(this::notFound);
        checkVersion(draft.getVersion(), expectedVersion);
        if (draft.getApprovalStatus() != TemplateApprovalStatus.DRAFT) {
            throw conflict("DOCUMENT_TEMPLATE_IMMUTABLE");
        }
        validator.validateDefinition(definition, allowedSourceFields, placeholders);
        draft.setSchema(mapper.valueToTree(definition.fields()));
        draft.setMapping(mapper.valueToTree(definition.mappings()));
        versions.flush();
        audit(access, AuditResource.TEMPLATE_VERSION, versionId, "UPDATE_DRAFT_MAPPING", draft.getVersion());
        return draft;
    }

    public Page<DocumentTemplate> listTemplates(TemplateAccess access, Pageable pageable) {
        requireAccess(access);
        return templates.findByOwnerScopeAndOwnerId(access.ownerScope(), access.ownerId(),
                boundedPageable(pageable, Sort.by(Sort.Direction.ASC, "code", "templateId")));
    }

    public Page<DocumentTemplateVersion> listVersions(TemplateAccess access, String templateId, Pageable pageable) {
        requireOwned(access, templates.findById(templateId).orElseThrow(this::notFound));
        // Repository method already orders by versionNumber desc; only bound the page.
        return versions.findByTemplateIdOrderByVersionNumberDesc(templateId,
                boundedPageable(pageable, Sort.unsorted()));
    }

    /**
     * Bounded paging for document reads: null/unpaged defaults to page 0 size 20,
     * size is clamped to 1..100, negative page is rejected, and a deterministic
     * default sort is applied when the caller supplied none. Caller sort is kept
     * as-is (property validation remains the repository/query layer's contract).
     */
    static Pageable boundedPageable(Pageable pageable, Sort defaultSort) {
        if (pageable == null || pageable.isUnpaged())
            return PageRequest.of(0, 20, defaultSort);
        if (pageable.getPageNumber() < 0)
            throw new BusinessException("DOCUMENT_INVALID_PAGE", HttpStatus.BAD_REQUEST);
        int size = Math.min(100, Math.max(1, pageable.getPageSize()));
        Sort sort = pageable.getSort().isSorted() ? pageable.getSort() : defaultSort;
        return PageRequest.of(pageable.getPageNumber(), size, sort);
    }

    @Transactional
    public void retireTemplate(TemplateAccess access, String templateId, long expectedVersion) {
        var template = lockTemplate(access, templateId);
        checkVersion(template.getVersion(), expectedVersion);
        if (template.getStatus() == TemplateStatus.RETIRED)
            return;
        if (versions.existsByTemplateIdAndApprovalStatusIn(templateId,
                List.of(TemplateApprovalStatus.APPROVED, TemplateApprovalStatus.IN_REVIEW))) {
            throw conflict("DOCUMENT_TEMPLATE_RETIREMENT_REQUIRES_POLICY");
        }
        template.setStatus(TemplateStatus.RETIRED);
        template.setUpdatedAt(Instant.now());
        templates.flush();
        audit(access, AuditResource.TEMPLATE, templateId, "RETIRE_TEMPLATE", template.getVersion());
    }

    @Transactional
    public void retireVersion(TemplateAccess access, String templateId, String versionId, long expectedVersion) {
        lockTemplate(access, templateId);
        var version = versions.findByTemplateIdAndVersionId(templateId, versionId).orElseThrow(this::notFound);
        checkVersion(version.getVersion(), expectedVersion);
        if (version.getApprovalStatus() == TemplateApprovalStatus.RETIRED)
            return;
        if (version.getApprovalStatus() != TemplateApprovalStatus.DRAFT
                && version.getApprovalStatus() != TemplateApprovalStatus.REJECTED) {
            throw conflict("DOCUMENT_VERSION_RETIREMENT_REQUIRES_POLICY");
        }
        version.setApprovalStatus(TemplateApprovalStatus.RETIRED);
        versions.flush();
        audit(access, AuditResource.TEMPLATE_VERSION, versionId, "RETIRE_VERSION", version.getVersion());
    }

    private DocumentTemplate lockTemplate(TemplateAccess access, String templateId) {
        requireAccess(access);
        return requireOwned(access, templates.lockById(required(templateId)).orElseThrow(this::notFound));
    }

    private DocumentTemplate requireOwned(TemplateAccess access, DocumentTemplate template) {
        requireAccess(access);
        if (template.getOwnerScope() != access.ownerScope()
                || !Objects.equals(template.getOwnerId(), access.ownerId()))
            throw notFound();
        return template;
    }

    private void requireAccess(TemplateAccess access) {
        if (access == null || access.ownerScope() == null || !present(access.membershipId())
                || !present(access.assignmentDomain()) || !present(access.assignmentId())) {
            throw new BusinessException("DOCUMENT_ACTOR_EVIDENCE_REQUIRED", HttpStatus.FORBIDDEN);
        }
        boolean scopeMatches = switch (access.ownerScope()) {
            case SYSTEM -> access.ownerId() == null && access.merchantId() == null && access.storeId() == null;
            case MERCHANT -> present(access.ownerId()) && access.ownerId().equals(access.merchantId())
                    && access.storeId() == null;
            case STORE -> present(access.merchantId()) && present(access.ownerId())
                    && access.ownerId().equals(access.storeId());
        };
        if (!scopeMatches)
            throw new BusinessException("DOCUMENT_OWNER_SCOPE_DENIED", HttpStatus.FORBIDDEN);
    }

    private void checkVersion(Long actual, long expected) {
        if (actual == null || actual != expected)
            throw conflict("DOCUMENT_VERSION_CHANGED");
    }

    private void requireActive(DocumentTemplate template) {
        if (template.getStatus() != TemplateStatus.ACTIVE)
            throw conflict("DOCUMENT_TEMPLATE_RETIRED");
    }

    private void audit(TemplateAccess access, AuditResource resource, String id, String action, long version) {
        var reference = JsonNodeFactory.instance.objectNode().put("version", version);
        audits.save(DocumentAudit.builder()
                .auditId(UUID.randomUUID().toString())
                .merchantId(access.merchantId())
                .storeId(access.storeId())
                .resourceType(resource)
                .resourceId(id)
                .actorType(AuditActorType.USER)
                .actorMembershipId(access.membershipId())
                .actorAssignmentDomain(access.assignmentDomain())
                .actorAssignmentId(access.assignmentId())
                .action(action)
                .afterRef(reference)
                .occurredAt(Instant.now())
                .build());
    }

    private String required(String value) {
        if (!present(value))
            throw new BusinessException("DOCUMENT_VALUE_REQUIRED", HttpStatus.BAD_REQUEST);
        return optional(value);
    }

    private String optional(String value) {
        if (value == null)
            return null;
        String normalized = value.strip();
        if (normalized.length() > 255)
            throw new BusinessException("DOCUMENT_VALUE_TOO_LONG", HttpStatus.BAD_REQUEST);
        return normalized.isEmpty() ? null : normalized;
    }

    private boolean present(String value) {
        return value != null && !value.isBlank();
    }

    private BusinessException notFound() {
        return new BusinessException("DOCUMENT_TEMPLATE_NOT_FOUND", HttpStatus.NOT_FOUND);
    }

    private BusinessException conflict(String code) {
        return new BusinessException(code, HttpStatus.CONFLICT);
    }
}
