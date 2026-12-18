package com.posadvance.platform.membership.internal.basicinfo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/** Unit test chuẩn hóa SĐT/tên của engine MB-03 (không cần DB). */
class MemberBasicInfoEngineTest {

    @Test
    void normalizePhoneFollowsMb01Order() {
        assertEquals("0901234567", MemberBasicInfoEngine.normalizePhone("+84 901 234 567"));
        assertEquals("0901234567", MemberBasicInfoEngine.normalizePhone("+840901234567"));
        assertEquals("0901234567", MemberBasicInfoEngine.normalizePhone("(090) 123-4567"));
        assertEquals("0901234567", MemberBasicInfoEngine.normalizePhone("090.123.4567"));
        assertNull(MemberBasicInfoEngine.normalizePhone(null));
        assertNull(MemberBasicInfoEngine.normalizePhone("   "));
        assertNull(MemberBasicInfoEngine.normalizePhone("---"));
        assertNull(MemberBasicInfoEngine.normalizePhone("..."));
    }

    @Test
    void normalizeNameTrimsAndCollapsesSpaces() {
        assertEquals("Văn A", MemberBasicInfoEngine.normalizeName("  Văn   A "));
        assertNull(MemberBasicInfoEngine.normalizeName("   "));
        assertNull(MemberBasicInfoEngine.normalizeName(null));
    }
}
