package com.posadvance.platform.accounting.internal.service;

import com.posadvance.platform.accounting.api.*;
import com.posadvance.platform.accounting.internal.entity.*;
import com.posadvance.platform.accounting.internal.domain.JournalPostingGuard;
import com.posadvance.platform.accounting.internal.enums.JournalEntryStatus;
import com.posadvance.platform.accounting.internal.enums.JournalEntryType;
import com.posadvance.platform.accounting.internal.exception.AccountingPeriodClosedException;
import com.posadvance.platform.accounting.internal.exception.DuplicateBusinessPostingException;
import com.posadvance.platform.accounting.internal.exception.InvalidJournalStateException;
import com.posadvance.platform.accounting.internal.exception.UnbalancedJournalException;
import com.posadvance.platform.accounting.internal.repository.AccountingAuditRepository;
import com.posadvance.platform.accounting.internal.repository.AccountRepository;
import com.posadvance.platform.accounting.internal.repository.JournalEntryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class PostingServiceImpl implements PostingService {

    private final JournalEntryRepository journalEntryRepository;
    private final AccountRepository accountRepository;
    private final ChartOfAccountsService chartOfAccountsService;
    private final AccountingPeriodService accountingPeriodService;
    private final AccountingAuditRepository accountingAuditRepository;

    private static final AtomicLong SEQUENCE_GENERATOR = new AtomicLong(System.currentTimeMillis() % 100000);

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public JournalEntryDto postJournal(CreateJournalEntryCommand command) {
        log.info("Bắt đầu xử lý ghi sổ bút toán: merchantId={}, businessPostingKey={}", 
                command.getMerchantId(), command.getBusinessPostingKey());

        // 1. Kiểm tra chống trùng lặp theo businessPostingKey
        if (command.getBusinessPostingKey() != null && !command.getBusinessPostingKey().isBlank()) {
            if (journalEntryRepository.existsByMerchantIdAndBusinessPostingKey(command.getMerchantId(), command.getBusinessPostingKey())) {
                throw new DuplicateBusinessPostingException(command.getBusinessPostingKey());
            }
        }

        // 2. Kiểm tra số lượng dòng
        if (command.getLines() == null || command.getLines().size() < 2) {
            throw new UnbalancedJournalException("Bút toán phải có tối thiểu 2 dòng (tìm thấy: " 
                    + (command.getLines() == null ? 0 : command.getLines().size()) + ")");
        }

        // 3. Kiểm tra cân đối Nợ = Có ở DTO
        BigDecimal totalDebit = BigDecimal.ZERO;
        BigDecimal totalCredit = BigDecimal.ZERO;
        for (CreateJournalLineCommand lineCmd : command.getLines()) {
            totalDebit = totalDebit.add(lineCmd.getDebitAmount() != null ? lineCmd.getDebitAmount() : BigDecimal.ZERO);
            totalCredit = totalCredit.add(lineCmd.getCreditAmount() != null ? lineCmd.getCreditAmount() : BigDecimal.ZERO);
        }

        if (totalDebit.compareTo(totalCredit) != 0) {
            throw new UnbalancedJournalException(totalDebit, totalCredit);
        }
        // DEC-12: mỗi dòng một phía, dương; bút toán đã POSTED bất biến, sửa bằng đảo/điều chỉnh.
        JournalPostingGuard.validateBalanced(command.getLines().stream()
                .map(l -> new JournalPostingGuard.Line(l.getDebitAmount(), l.getCreditAmount())).toList());

        // 4. Xác định và kiểm tra trạng thái kỳ kế toán
        LocalDate postingDate = command.getPostingDate() != null ? command.getPostingDate() : LocalDate.now();
        AccountingPeriod period = accountingPeriodService.getOrCreateMonthlyPeriod(command.getMerchantId(), command.getStoreId(), postingDate);
        if (!period.isOpen()) {
            throw new AccountingPeriodClosedException(period.getPeriodCode(), period.getLockStatus().name());
        }

        // 5. Sinh số chứng từ duy nhất tăng dần
        long seq = SEQUENCE_GENERATOR.incrementAndGet();
        String entryNumber = String.format("JE-%s-%06d", period.getPeriodCode().replace("-", ""), seq);

        // 6. Khởi tạo JournalEntry
        JournalEntry entry = new JournalEntry(
                command.getMerchantId(),
                command.getStoreId(),
                entryNumber,
                command.getEntryType() != null ? command.getEntryType() : JournalEntryType.STANDARD,
                command.getEntryDate() != null ? command.getEntryDate() : LocalDate.now(),
                postingDate,
                period.getFiscalYearId(),
                period.getId(),
                command.getBusinessPostingKey(),
                command.getSourceModule(),
                command.getSourceDocumentType(),
                command.getSourceDocumentId(),
                command.getSourceEventId(),
                command.getCorrelationId(),
                command.getDescription(),
                command.getActorId() != null ? command.getActorId() : "SYSTEM"
        );

        // 7. Thêm từng dòng chi tiết sau khi kiểm tra tài khoản và Tenant Isolation
        for (CreateJournalLineCommand lineCmd : command.getLines()) {
            Account account;
            if (lineCmd.getAccountId() != null) {
                account = chartOfAccountsService.getAccountAndVerifyTenant(command.getMerchantId(), lineCmd.getAccountId());
            } else if (lineCmd.getAccountCode() != null) {
                account = chartOfAccountsService.findAccountByCode(command.getMerchantId(), lineCmd.getAccountCode());
            } else {
                throw new IllegalArgumentException("Mỗi dòng bút toán phải có accountId hoặc accountCode");
            }

            chartOfAccountsService.validatePostable(account);
            entry.addLine(account.getId(), lineCmd.getDebitAmount(), lineCmd.getCreditAmount(), lineCmd.getDescription(), lineCmd.getPartnerId());
        }

        // 8. Lưu ở trạng thái DRAFT trước và 9. Chuyển sang POSTED
        JournalEntry saved;
        try {
            JournalEntry savedDraft = journalEntryRepository.saveAndFlush(entry);
            savedDraft.post(command.getActorId() != null ? command.getActorId() : "SYSTEM");
            saved = journalEntryRepository.saveAndFlush(savedDraft);
        } catch (DataIntegrityViolationException e) {
            if (isDuplicateBusinessPostingKeyViolation(e, command.getBusinessPostingKey())) {
                log.warn("Phát hiện xung đột đồng thời businessPostingKey [{}]: unique constraint uq_journal_business_key violated",
                        command.getBusinessPostingKey());
                throw new DuplicateBusinessPostingException(command.getBusinessPostingKey());
            }
            throw e;
        }
        log.info("Đã ghi sổ thành công bút toán: ID={}, entryNumber={}, Total={}", 
                saved.getId(), saved.getEntryNumber(), saved.getTotalDebit());

        // 10. Ghi vết kiểm toán
        String entryIdStr = saved.getId() != null ? saved.getId().toString() : "NEW_ENTRY";
        recordAudit(saved.getMerchantId(), "JOURNAL_ENTRY", entryIdStr, "POST", 
                null, "{\"entryNumber\":\"" + saved.getEntryNumber() + "\",\"total\":\"" + saved.getTotalDebit() + "\"}",
                command.getActorId(), "Bút toán ghi sổ thành công");

        return mapToDto(saved);
    }

    @Override
    @Transactional
    public JournalEntryDto reverseJournal(ReverseJournalEntryCommand command) {
        log.info("Bắt đầu xử lý đảo bút toán: originalEntryId={}, merchantId={}", 
                command.getOriginalEntryId(), command.getMerchantId());

        JournalEntry original = journalEntryRepository.findByIdAndMerchantId(command.getOriginalEntryId(), command.getMerchantId())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy bút toán gốc: " + command.getOriginalEntryId()));

        if (original.getStatus() != JournalEntryStatus.POSTED) {
            throw new InvalidJournalStateException("Chỉ bút toán đã POSTED mới được phép đảo. Trạng thái hiện tại: " + original.getStatus());
        }

        if (original.getReversedByEntryId() != null) {
            throw new InvalidJournalStateException("Bút toán này đã bị đảo trước đó bởi ID: " + original.getReversedByEntryId());
        }

        // Kiểm tra kỳ của ngày đảo
        LocalDate revDate = command.getReversalPostingDate() != null ? command.getReversalPostingDate() : LocalDate.now();
        AccountingPeriod revPeriod = accountingPeriodService.getOrCreateMonthlyPeriod(command.getMerchantId(), original.getStoreId(), revDate);
        if (!revPeriod.isOpen()) {
            throw new AccountingPeriodClosedException(revPeriod.getPeriodCode(), revPeriod.getLockStatus().name());
        }

        String revNumber = "REV-" + original.getEntryNumber();
        String revBusinessKey = "REVERSAL:" + original.getEntryNumber();

        JournalEntry reversalEntry = new JournalEntry(
                command.getMerchantId(),
                original.getStoreId(),
                revNumber,
                JournalEntryType.REVERSAL,
                LocalDate.now(),
                revDate,
                revPeriod.getFiscalYearId(),
                revPeriod.getId(),
                revBusinessKey,
                "ACCOUNTING",
                "JOURNAL_REVERSAL",
                original.getId() != null ? original.getId().toString() : original.getEntryNumber(),
                null,
                original.getCorrelationId(),
                "Bút toán đảo cho " + original.getEntryNumber() + ". Lý do: " + command.getReversalReason(),
                command.getActorId() != null ? command.getActorId() : "SYSTEM"
        );

        // Đảo Nợ thành Có, Có thành Nợ
        for (JournalLine origLine : original.getLines()) {
            reversalEntry.addLine(
                    origLine.getAccountId(),
                    origLine.getCreditAmount(), // Đảo Nợ
                    origLine.getDebitAmount(),  // Đảo Có
                    "Đảo: " + origLine.getDescription(),
                    origLine.getPartnerId()
            );
        }

        // Lưu ở trạng thái DRAFT trước để Hibernate insert Header và toàn bộ Lines
        JournalEntry savedDraft = journalEntryRepository.saveAndFlush(reversalEntry);

        // Chuyển sang POSTED và flush để trigger kiểm tra cân đối các dòng
        savedDraft.post(command.getActorId() != null ? command.getActorId() : "SYSTEM");
        JournalEntry savedReversal = journalEntryRepository.saveAndFlush(savedDraft);

        // Đánh dấu bút toán gốc là REVERSED
        original.markReversed(savedReversal.getId(), command.getActorId());
        journalEntryRepository.saveAndFlush(original);

        log.info("Đã tạo bút toán đảo thành công: ID={}, revNumber={}", savedReversal.getId(), savedReversal.getEntryNumber());

        String origIdStr = original.getId() != null ? original.getId().toString() : original.getEntryNumber();
        recordAudit(command.getMerchantId(), "JOURNAL_ENTRY", origIdStr, "REVERSE",
                "{\"status\":\"POSTED\"}", "{\"status\":\"REVERSED\",\"reversedBy\":\"" + savedReversal.getEntryNumber() + "\"}",
                command.getActorId(), command.getReversalReason());

        return mapToDto(savedReversal);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<JournalEntryDto> getJournalEntry(String merchantId, UUID entryId) {
        return journalEntryRepository.findByIdAndMerchantId(entryId, merchantId)
                .map(this::mapToDto);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<JournalEntryDto> getJournalEntryByBusinessKey(String merchantId, String businessPostingKey) {
        return journalEntryRepository.findByMerchantIdAndBusinessPostingKey(merchantId, businessPostingKey)
                .map(this::mapToDto);
    }

    private void recordAudit(String merchantId, String entityType, String entityId, 
                             String action, String oldState, String newState, 
                             String actorId, String reason) {
        AccountingAudit audit = new AccountingAudit(
                merchantId, entityType, entityId, action, oldState, newState, actorId, "OPERATOR", reason
        );
        accountingAuditRepository.save(audit);
    }

    private JournalEntryDto mapToDto(JournalEntry entry) {
        // Thu thập thông tin tài khoản để map tên và code
        Map<UUID, Account> accountMap = accountRepository.findAllById(
                entry.getLines().stream().map(JournalLine::getAccountId).collect(Collectors.toSet())
        ).stream().collect(Collectors.toMap(Account::getId, a -> a));

        List<JournalLineDto> lineDtos = entry.getLines().stream().map(l -> {
            Account acc = accountMap.get(l.getAccountId());
            return JournalLineDto.builder()
                    .id(l.getId())
                    .lineNumber(l.getLineNumber())
                    .accountId(l.getAccountId())
                    .accountCode(acc != null ? acc.getCode() : null)
                    .accountName(acc != null ? acc.getName() : null)
                    .debitAmount(l.getDebitAmount())
                    .creditAmount(l.getCreditAmount())
                    .currencyCode(l.getCurrencyCode())
                    .description(l.getDescription())
                    .partnerId(l.getPartnerId())
                    .build();
        }).collect(Collectors.toList());

        return JournalEntryDto.builder()
                .id(entry.getId())
                .merchantId(entry.getMerchantId())
                .storeId(entry.getStoreId())
                .entryNumber(entry.getEntryNumber())
                .entryType(entry.getEntryType())
                .status(entry.getStatus())
                .entryDate(entry.getEntryDate())
                .postingDate(entry.getPostingDate())
                .fiscalYearId(entry.getFiscalYearId())
                .accountingPeriodId(entry.getAccountingPeriodId())
                .totalDebit(entry.getTotalDebit())
                .totalCredit(entry.getTotalCredit())
                .currencyCode(entry.getCurrencyCode())
                .businessPostingKey(entry.getBusinessPostingKey())
                .sourceModule(entry.getSourceModule())
                .sourceDocumentType(entry.getSourceDocumentType())
                .sourceDocumentId(entry.getSourceDocumentId())
                .sourceEventId(entry.getSourceEventId())
                .correlationId(entry.getCorrelationId())
                .description(entry.getDescription())
                .reversedByEntryId(entry.getReversedByEntryId())
                .postedAt(entry.getPostedAt())
                .postedBy(entry.getPostedBy())
                .createdAt(entry.getCreatedAt())
                .createdBy(entry.getCreatedBy())
                .lines(lineDtos)
                .build();
    }

    private boolean isDuplicateBusinessPostingKeyViolation(DataIntegrityViolationException e, String businessPostingKey) {
        String msg = e.getMessage() != null ? e.getMessage() : "";
        Throwable root = e.getMostSpecificCause();
        String rootMsg = root != null && root.getMessage() != null ? root.getMessage() : "";
        return msg.contains("uq_journal_business_key")
                || rootMsg.contains("uq_journal_business_key")
                || (businessPostingKey != null && (msg.contains(businessPostingKey) || rootMsg.contains(businessPostingKey)));
    }
}
