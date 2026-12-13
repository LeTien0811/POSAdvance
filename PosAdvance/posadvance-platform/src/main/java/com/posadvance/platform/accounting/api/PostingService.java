package com.posadvance.platform.accounting.api;

import java.util.Optional;
import java.util.UUID;

public interface PostingService {
    /**
     * Ghi nhận và post một bút toán mới vào Sổ cái kép.
     * Kiểm tra cân đối Nợ = Có, trạng thái kỳ mở, tài khoản lá hợp lệ, chống trùng businessPostingKey.
     */
    JournalEntryDto postJournal(CreateJournalEntryCommand command);

    /**
     * Tạo bút toán đảo để sửa sai hoặc hủy một bút toán đã POSTED.
     */
    JournalEntryDto reverseJournal(ReverseJournalEntryCommand command);

    /**
     * Lấy thông tin bút toán theo ID và merchantId (Bảo vệ Tenant Isolation).
     */
    Optional<JournalEntryDto> getJournalEntry(String merchantId, UUID entryId);

    /**
     * Lấy thông tin bút toán theo businessPostingKey.
     */
    Optional<JournalEntryDto> getJournalEntryByBusinessKey(String merchantId, String businessPostingKey);
}
