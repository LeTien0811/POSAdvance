package com.posadvance.platform.order.internal.service;

import com.posadvance.platform.order.internal.dto.response.TaxAggregationResponse;
import org.junit.jupiter.api.Test;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;

class SalesTaxDocxRendererTest {
    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final String W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";

    @Test
    void usesFixedSectionsWithSeparateGroupsAndExactAmounts() throws Exception {
        var parts = parts(SalesTaxDocxRenderer.render(example(true, true)));
        assertEquals(List.of("[Content_Types].xml", "_rels/.rels", "word/_rels/document.xml.rels",
                "word/document.xml", "word/styles.xml"), List.copyOf(parts.keySet()));
        var document = xml(parts.get("word/document.xml"));
        String text = document.getDocumentElement().getTextContent();
        assertTrue(text.contains("Chuỗi kinh doanh: Việt & <Đối chiếu>"));
        assertTrue(text.contains("Quý"));
        assertTrue(text.contains("đến trước 01/07/2026"));
        assertTrue(text.contains("26/06/2026 08:45:10 +07:00"));
        assertTrue(text.contains("Khấu trừ"));
        assertTrue(text.contains("Trực tiếp trên doanh thu"));
        assertTrue(text.contains("123.456.789,125"));
        assertTrue(text.contains("−2.500,75"));
        assertTrue(text.contains("Không phải tờ khai thuế chính thức"));
        assertTrue(text.contains("VAT đầu ra thuần"));
        assertTrue(text.contains("VAT theo doanh thu thuần"));
        assertTrue(text.contains("Số ngoại lệ ghi nhận trong kỳ: 2"));
        assertTrue(text.contains("không phân bổ giảm trừ xuống từng mức thuế suất"));
        assertTrue(text.contains("không cộng với VAT đầu ra của nhóm khấu trừ"));
        assertEquals(3, document.getElementsByTagNameNS(W, "tbl").getLength());
        assertEquals(3, document.getElementsByTagNameNS(W, "tblHeader").getLength());
        for (byte[] part : parts.values()) {
            xml(part);
            String raw = new String(part, java.nio.charset.StandardCharsets.UTF_8);
            assertFalse(raw.contains("ORDER-IDENTIFIER"));
            assertFalse(raw.contains("BUYER-IDENTIFIER"));
            assertFalse(raw.contains("MERCHANT-IDENTIFIER"));
            assertFalse(raw.contains("TargetMode=\"External\""));
        }
    }

    @Test
    void emptyMarksNoEvidenceInsteadOfShowingFabricatedZeroTotals() throws Exception {
        String text = body(SalesTaxDocxRenderer.render(example(false, false)));
        assertTrue(text.contains("Không có chứng từ đủ điều kiện tổng hợp"));
        assertTrue(text.contains("không khẳng định không có giao dịch hoặc nghĩa vụ thuế"));
        assertFalse(text.contains("Giá trị bán ra thuần gồm VAT"));
        assertFalse(text.contains("VAT theo doanh thu thuần"));
    }

    @Test
    void directOnlyDoesNotPrintEmptyCreditTotals() throws Exception {
        String text = body(SalesTaxDocxRenderer.render(example(false, true)));
        assertTrue(text.contains("Doanh thu thuần"));
        assertFalse(text.contains("VAT đầu ra thuần"));
        assertFalse(text.contains("Không có chứng từ đủ điều kiện tổng hợp"));
    }

    @Test
    void creditOnlyDoesNotPrintEmptyDirectTotals() throws Exception {
        String text = body(SalesTaxDocxRenderer.render(example(true, false)));
        assertTrue(text.contains("VAT đầu ra thuần"));
        assertFalse(text.contains("VAT theo doanh thu thuần"));
        assertTrue(text.contains("Thuế suất 0%"));
    }

    private static String body(byte[] bytes) throws Exception {
        return xml(parts(bytes).get("word/document.xml")).getDocumentElement().getTextContent();
    }

    private static Map<String, byte[]> parts(byte[] data) throws Exception {
        var map = new LinkedHashMap<String, byte[]>();
        try (var input = new ZipInputStream(new ByteArrayInputStream(data))) {
            for (var entry = input.getNextEntry(); entry != null; entry = input.getNextEntry())
                map.put(entry.getName(), input.readAllBytes());
        }
        return map;
    }

    private static org.w3c.dom.Document xml(byte[] bytes) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        return factory.newDocumentBuilder().parse(new ByteArrayInputStream(bytes));
    }

    static TaxAggregationResponse example(boolean credit, boolean direct) {
        var gross = new BigDecimal("123456789.125");
        var negative = new BigDecimal("-2500.75");
        var classification = new TaxAggregationResponse.Classification("ZERO_RATE", "VAT_0", ZERO,
                gross, ZERO, ZERO, ZERO, 2, 1, List.of("ORDER-IDENTIFIER"));
        var totals = new TaxAggregationResponse.Totals(gross, ZERO, ZERO, ZERO, gross,
                1, 2, new BigDecimal("123459289.875"), ZERO,
                new BigDecimal("123459289.875"), ZERO, negative);
        var completeness = new TaxAggregationResponse.Completeness(1, 1, List.of("BUYER-IDENTIFIER"),
                1, 2, 1, 0, ZERO, List.of("UNCLASSIFIED_ORDERS_EXCLUDED_FROM_TOTALS"));
        var directTotals = new TaxAggregationResponse.DirectTurnover(gross, BigDecimal.ONE, ZERO, ZERO,
                gross, BigDecimal.ONE, 1, 0);
        return new TaxAggregationResponse("MERCHANT-IDENTIFIER", "2026-Q2", "QUARTER", "2026-04-01T00:00:00",
                "2026-07-01T00:00:00", "DRAFT", "SAVED_TAX_POINT_AND_RETURN_APPROVAL", "MISSING",
                credit ? List.of(classification) : List.of(), totals, completeness, "Việt & <Đối chiếu>\u0001",
                "QUARTER", "CREDIT_METHOD", "Asia/Ho_Chi_Minh", "IN_PROGRESS",
                "2026-06-26T08:45:10+07:00", "Từ 01/04/2026 00:00:00 đến trước 01/07/2026 00:00:00 (Asia/Ho_Chi_Minh)",
                2, credit, direct ? directTotals : null);
    }
}
