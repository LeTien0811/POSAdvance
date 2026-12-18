package com.posadvance.platform.membership.internal.basicinfo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class MemberProfileMailQueueTest {

    @Test
    void maskPhoneKeepsTwoHeadThreeTail() {
        assertEquals("09•• ••• 678", MemberProfileMailQueue.maskPhone("0901234678"));
        assertNull(MemberProfileMailQueue.maskPhone(null));
        assertNull(MemberProfileMailQueue.maskPhone("  "));
    }

    @Test
    void systemActorDisplayHidesAdminName() {
        assertEquals("Quản trị viên hệ thống POSAdvance",
                MemberProfileMailQueue.actorDisplay("SYSTEM", "Tên Admin Thật"));
        assertEquals("Quản lý A", MemberProfileMailQueue.actorDisplay("CUSTOMER", "Quản lý A"));
    }

    @Test
    void mailRetryBackoffFiveAttempts() {
        assertEquals(Duration.ofSeconds(30), MemberProfileMailWorker.delayForAttempt(1));
        assertEquals(Duration.ofMinutes(2), MemberProfileMailWorker.delayForAttempt(2));
        assertEquals(Duration.ofMinutes(10), MemberProfileMailWorker.delayForAttempt(3));
        assertEquals(Duration.ofMinutes(30), MemberProfileMailWorker.delayForAttempt(4));
        assertEquals(Duration.ofHours(2), MemberProfileMailWorker.delayForAttempt(5));
    }

    @Test
    void renderRemovedPhone() {
        var mail = new MemberProfileMailWorker.ClaimedMail(UUID.randomUUID(), "PHONE",
                "member@example.com", "Ly Phạm", "Quản trị viên hệ thống POSAdvance",
                "09•• ••• 678", "Đã gỡ bỏ", "Cập nhật theo yêu cầu", Instant.now(), 0,
                UUID.randomUUID());
        var rendered = MemberProfileMailWorker.render(mail);
        assertTrue(rendered.plainText().contains("Đã gỡ bỏ"));
        assertTrue(rendered.plainText().contains("09•• ••• 678"));
    }
}
