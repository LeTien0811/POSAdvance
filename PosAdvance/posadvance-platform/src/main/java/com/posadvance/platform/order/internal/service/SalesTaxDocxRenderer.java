package com.posadvance.platform.order.internal.service;

import com.posadvance.platform.order.internal.dto.response.TaxAggregationResponse;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Objects;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Fixed summary template for the already-authorized tax aggregation. No queries or model calls. */
public final class SalesTaxDocxRenderer {
    private static final String W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    private static final String REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships/";
    private static final String PKG = "http://schemas.openxmlformats.org/package/2006/";
    private static final String XML = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>";
    private static final String DOC_TYPE = "application/vnd.openxmlformats-officedocument.wordprocessingml.";
    private static final DateTimeFormatter AS_OF = DateTimeFormatter.ofPattern("dd/MM/uuuu HH:mm:ss XXX");
    private static final String UNKNOWN = "Chưa có dữ liệu";

    private SalesTaxDocxRenderer() {}

    public static byte[] render(TaxAggregationResponse report) {
        Objects.requireNonNull(report, "report");
        var doc = new StringBuilder(XML).append("<w:document xmlns:w=\"").append(W).append("\"><w:body>");
        paragraph(doc, "Title", "Báo cáo tổng hợp bán ra theo kỳ");
        paragraph(doc, "Subtitle", "Dữ liệu hỗ trợ đối chiếu thuế GTGT. Không phải tờ khai thuế chính thức.");
        paragraph(doc, null, "Chuỗi kinh doanh: " + value(report.merchantName()));
        paragraph(doc, null, "Kỳ báo cáo: " + value(report.period()) + " (" + periodType(report.periodType()) + ")");
        paragraph(doc, null, "Khoảng ghi nhận: " + value(report.periodWindowLabel()));
        paragraph(doc, null, "Số liệu đến: " + asOf(report.periodAsOf())
                + ". " + periodStatus(report.periodStatus()) + ". Trạng thái báo cáo: Bản nháp.");
        paragraph(doc, null, "Phương pháp cấu hình hiện tại: " + method(report.calculationMethod())
                + ". Các nhóm dưới đây theo phương pháp ghi trên chứng từ nguồn, không cộng gộp.");
        paragraph(doc, "Note", "Căn cứ ghi nhận: mốc thuế đã lưu của đơn bán và thời điểm duyệt ca trả hàng.");

        if (report.creditEvidence()) credit(doc, report);
        if (report.directTurnover() != null) direct(doc, report.directTurnover());
        if (!report.creditEvidence() && report.directTurnover() == null) {
            paragraph(doc, "Heading1", "Tổng hợp trong kỳ");
            paragraph(doc, null, "Không có chứng từ đủ điều kiện tổng hợp trong kỳ đã chọn. "
                    + "Kết quả này không khẳng định không có giao dịch hoặc nghĩa vụ thuế.");
        }

        paragraph(doc, "Heading1", "Phạm vi đối chiếu");
        paragraph(doc, null, "Số ngoại lệ ghi nhận trong kỳ: " + number(report.exceptionCount()) + ".");
        var completeness = report.completeness();
        if (completeness != null) {
            if (completeness.unclassifiedOrderCount() > 0)
                paragraph(doc, null, "Đơn chưa phân loại, không đưa vào tổng: " + number(completeness.unclassifiedOrderCount()) + ".");
            if (completeness.missingTaxPointCount() > 0)
                paragraph(doc, null, "Đơn đã tính thuế nhưng thiếu mốc thuế: " + number(completeness.missingTaxPointCount()) + ".");
            if (completeness.returnsVatEvidenceMissingCount() > 0)
                paragraph(doc, null, "Ca trả thiếu chứng cứ VAT điều chỉnh: " + number(completeness.returnsVatEvidenceMissingCount())
                        + ". Số VAT ròng của nhóm khấu trừ có thể cao hơn mức sau đối chiếu.");
            if (completeness.debtAwaitingPaymentOrderCount() > 0)
                paragraph(doc, null, "Đơn công nợ chưa thanh toán được báo riêng: " + number(completeness.debtAwaitingPaymentOrderCount()) + ".");
        }
        paragraph(doc, "Note", "Chưa đưa thuế đầu vào vào báo cáo vì chưa có chứng từ đủ điều kiện đã xác minh. "
                + "Không dùng tài liệu này để kết luận số thuế phải nộp.");
        doc.append("<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/>"
                + "<w:pgMar w:top=\"1134\" w:right=\"1134\" w:bottom=\"1134\" w:left=\"1134\" "
                + "w:header=\"567\" w:footer=\"567\" w:gutter=\"0\"/></w:sectPr></w:body></w:document>");
        return pack(doc.toString());
    }

    private static void credit(StringBuilder doc, TaxAggregationResponse report) {
        var t = report.totals();
        paragraph(doc, "Heading1", "Khấu trừ");
        paragraph(doc, "Lead", "Đơn bán: " + number(t.orderCount()) + ". Ca trả đã duyệt: " + number(t.returnCaseCount()) + ".");
        metrics(doc, new String[][] {
            {"Giá trị bán ra gồm VAT", money(t.customerPayable())},
            {"Giảm trừ bán ra gồm VAT", money(t.returnsApprovedAmount())},
            {"Giá trị bán ra thuần gồm VAT", money(t.netCustomerPayable())},
            {"VAT đầu ra gộp", money(t.vatAmount())},
            {"VAT giảm trừ đã duyệt", money(t.returnsVatAmount())},
            {"VAT đầu ra thuần", money(t.netVatAmount())}
        });
        if (report.classifications() != null && !report.classifications().isEmpty()) {
            paragraph(doc, "Heading2", "Phân loại bán ra trước giảm trừ (VND)");
            int[] widths = {2180, 1830, 1830, 1830, 1830};
            startTable(doc, widths, "Phân loại", "Tiền tính thuế", "VAT đầu ra", "Không chịu thuế", "Ngoài phạm vi");
            for (var row : report.classifications()) {
                String key = category(row.taxCategory());
                if (row.taxRateCode() != null && !row.taxRateCode().isBlank()) key += " (" + row.taxRateCode() + ")";
                tableRow(doc, widths, false, false, key, money(row.taxableRevenue()), money(row.vatAmount()),
                        money(row.nonTaxableAmount()), money(row.outsideScopeAmount()));
            }
            doc.append("</w:tbl>");
        }
        paragraph(doc, "Note", "Giảm trừ theo ngày duyệt ca trả, không theo kỳ đơn gốc. "
                + "Số giảm trừ trình bày theo giá trị ghi nhận và đã được cấn trừ ở chỉ tiêu thuần; "
                + "không phân bổ giảm trừ xuống từng mức thuế suất.");
    }

    private static void direct(StringBuilder doc, TaxAggregationResponse.DirectTurnover t) {
        paragraph(doc, "Heading1", "Trực tiếp trên doanh thu");
        paragraph(doc, "Lead", "Đơn bán: " + number(t.orderCount()) + ". Ca trả đã duyệt: " + number(t.returnCaseCount()) + ".");
        metrics(doc, new String[][] {
            {"Doanh thu bán ra", money(t.grossTurnoverAmount())},
            {"Doanh thu giảm trừ", money(t.returnsTurnoverAmount())},
            {"Doanh thu thuần", money(t.netTurnoverAmount())},
            {"VAT theo doanh thu của người bán", money(t.sellerVatAmount())},
            {"VAT theo doanh thu giảm trừ", money(t.returnsSellerVatAmount())},
            {"VAT theo doanh thu thuần", money(t.netSellerVatAmount())}
        });
        paragraph(doc, "Note", "VAT theo doanh thu của người bán không cộng vào tiền khách trả "
                + "và không cộng với VAT đầu ra của nhóm khấu trừ.");
    }

    private static void metrics(StringBuilder doc, String[][] rows) {
        int[] widths = {6750, 2750};
        startTable(doc, widths, "Chỉ tiêu", "Giá trị (VND)");
        for (int i = 0; i < rows.length; i++) tableRow(doc, widths, false, i < rows.length - 1, rows[i]);
        doc.append("</w:tbl>");
    }

    private static void startTable(StringBuilder doc, int[] widths, String... headers) {
        doc.append("<w:tbl><w:tblPr><w:tblW w:w=\"9500\" w:type=\"dxa\"/><w:tblBorders>");
        for (String edge : new String[]{"top", "left", "bottom", "right", "insideH", "insideV"})
            doc.append("<w:").append(edge).append(" w:val=\"single\" w:sz=\"4\" w:color=\"D9D9D9\"/>");
        doc.append("</w:tblBorders><w:tblLayout w:type=\"fixed\"/><w:tblCellMar>"
                + "<w:top w:w=\"55\" w:type=\"dxa\"/><w:left w:w=\"85\" w:type=\"dxa\"/>"
                + "<w:bottom w:w=\"55\" w:type=\"dxa\"/><w:right w:w=\"85\" w:type=\"dxa\"/>"
                + "</w:tblCellMar></w:tblPr><w:tblGrid>");
        for (int width : widths) doc.append("<w:gridCol w:w=\"").append(width).append("\"/>");
        doc.append("</w:tblGrid>");
        tableRow(doc, widths, true, true, headers);
    }

    private static void tableRow(StringBuilder doc, int[] widths, boolean header, boolean keepNext, String... cells) {
        doc.append("<w:tr><w:trPr><w:cantSplit/>");
        if (header) doc.append("<w:tblHeader/>");
        doc.append("</w:trPr>");
        for (int i = 0; i < cells.length; i++) {
            doc.append("<w:tc><w:tcPr><w:tcW w:type=\"dxa\" w:w=\"")
                    .append(widths[i]).append("\"/>");
            if (header) doc.append("<w:shd w:fill=\"E8EEF3\"/>");
            doc.append("</w:tcPr><w:p><w:pPr><w:pStyle w:val=\"TableText\"/>");
            if (keepNext) doc.append("<w:keepNext/>");
            if (i > 0) doc.append("<w:jc w:val=\"right\"/>");
            doc.append("</w:pPr>");
            run(doc, cells[i], header);
            doc.append("</w:p></w:tc>");
        }
        doc.append("</w:tr>");
    }

    private static void paragraph(StringBuilder doc, String style, String text) {
        doc.append("<w:p>");
        if (style != null) doc.append("<w:pPr><w:pStyle w:val=\"").append(style).append("\"/></w:pPr>");
        run(doc, text, false);
        doc.append("</w:p>");
    }

    private static void run(StringBuilder doc, String text, boolean bold) {
        doc.append("<w:r>");
        if (bold) doc.append("<w:rPr><w:b/></w:rPr>");
        doc.append("<w:t xml:space=\"preserve\">");
        text.codePoints().forEach(cp -> {
            switch (cp) {
                case '&' -> doc.append("&amp;");
                case '<' -> doc.append("&lt;");
                case '>' -> doc.append("&gt;");
                default -> {
                    if ((cp >= 0x20 && cp <= 0xD7FF) || (cp >= 0xE000 && cp <= 0xFFFD)
                            || (cp >= 0x10000 && cp <= 0x10FFFF)) doc.appendCodePoint(cp);
                    else if (Character.isWhitespace(cp)) doc.append(' ');
                }
            }
        });
        doc.append("</w:t></w:r>");
    }

    private static String value(String val) { return val == null || val.isBlank() ? UNKNOWN : val; }
    private static String periodType(String value) {
        return "MONTH".equals(value) ? "Tháng" : "QUARTER".equals(value) ? "Quý" : UNKNOWN;
    }
    private static String periodStatus(String value) {
        return "ENDED".equals(value) ? "Kỳ đã kết thúc" : "IN_PROGRESS".equals(value) ? "Kỳ đang diễn ra" : "Chưa có trạng thái kỳ";
    }
    private static String method(String value) {
        return "CREDIT_METHOD".equals(value) ? "Khấu trừ"
                : "DIRECT_METHOD".equals(value) ? "Trực tiếp trên doanh thu" : "Chưa có cấu hình";
    }
    private static String category(String value) {
        if (value == null) return UNKNOWN;
        return switch (value) {
            case "TAXABLE_RATE" -> "Chịu thuế GTGT";
            case "ZERO_RATE" -> "Thuế suất 0%";
            case "NON_TAXABLE" -> "Không chịu thuế";
            case "OUTSIDE_SCOPE" -> "Ngoài phạm vi";
            default -> "Phân loại theo chứng từ (" + value + ")";
        };
    }
    private static String asOf(String value) {
        if (value == null) return UNKNOWN;
        try { return AS_OF.format(OffsetDateTime.parse(value)); }
        catch (DateTimeParseException e) { return UNKNOWN; }
    }
    private static String number(long value) { return money(BigDecimal.valueOf(value)); }

    // Preserve stored precision, including negative net amounts; never recalculate amounts.
    private static String money(BigDecimal value) {
        if (value == null) return "—";
        String[] parts = value.abs().stripTrailingZeros().toPlainString().split("\\.", 2);
        var result = new StringBuilder(value.signum() < 0 ? "−" : "");
        for (int i = 0; i < parts[0].length(); i++) {
            if (i > 0 && (parts[0].length() - i) % 3 == 0) result.append('.');
            result.append(parts[0].charAt(i));
        }
        if (parts.length == 2) result.append(',').append(parts[1]);
        return result.toString();
    }

    private static byte[] pack(String document) {
        var buffer = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(buffer, StandardCharsets.UTF_8)) {
            put(zip, "[Content_Types].xml", XML + "<Types xmlns=\"" + PKG + "content-types\">"
                    + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                    + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                    + "<Override PartName=\"/word/document.xml\" ContentType=\"" + DOC_TYPE + "document.main+xml\"/>"
                    + "<Override PartName=\"/word/styles.xml\" ContentType=\"" + DOC_TYPE + "styles+xml\"/></Types>");
            put(zip, "_rels/.rels", relationship("officeDocument", "word/document.xml"));
            put(zip, "word/_rels/document.xml.rels", relationship("styles", "styles.xml"));
            put(zip, "word/document.xml", document);
            put(zip, "word/styles.xml", styles());
        } catch (IOException e) {
            throw new UncheckedIOException("Could not write sales tax DOCX", e);
        }
        return buffer.toByteArray();
    }

    private static void put(ZipOutputStream zip, String name, String xml) throws IOException {
        var entry = new ZipEntry(name);
        entry.setTime(0L);
        zip.putNextEntry(entry);
        zip.write(xml.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static String relationship(String type, String target) {
        return XML + "<Relationships xmlns=\"" + PKG + "relationships\"><Relationship Id=\"rId1\" Type=\""
                + REL + type + "\" Target=\"" + target + "\"/></Relationships>";
    }

    private static String styles() {
        return XML + "<w:styles xmlns:w=\"" + W + "\">"
                + "<w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/>"
                + "<w:pPr><w:spacing w:after=\"100\" w:line=\"254\" w:lineRule=\"auto\"/></w:pPr>"
                + "<w:rPr><w:rFonts w:ascii=\"Times New Roman\" w:hAnsi=\"Times New Roman\" w:eastAsia=\"Times New Roman\" w:cs=\"Times New Roman\"/>"
                + "<w:sz w:val=\"24\"/><w:szCs w:val=\"24\"/><w:lang w:val=\"vi-VN\"/></w:rPr></w:style>"
                + style("Title", "Title", 36, true, 0, 120, true, "")
                + style("Subtitle", "Subtitle", 24, true, 0, 190, true, "")
                + style("Heading1", "heading 1", 30, true, 220, 90, true, "<w:outlineLvl w:val=\"0\"/>")
                + style("Heading2", "heading 2", 24, true, 150, 75, true, "<w:outlineLvl w:val=\"1\"/>")
                + style("Lead", "Lead", 24, false, 0, 100, true, "")
                + style("Note", "Note", 22, false, 85, 95, false, "")
                + style("TableText", "Table Text", 22, false, 0, 0, false, "") + "</w:styles>";
    }

    private static String style(String id, String name, int size, boolean bold, int before, int after,
                                boolean keepNext, String outline) {
        return "<w:style w:type=\"paragraph\" w:styleId=\"" + id + "\"><w:name w:val=\"" + name
                + "\"/><w:basedOn w:val=\"Normal\"/><w:pPr>" + (keepNext ? "<w:keepNext/>" : "")
                + "<w:spacing w:before=\"" + before + "\" w:after=\"" + after + "\"/>" + outline
                + "</w:pPr><w:rPr>" + (bold ? "<w:b/>" : "") + "<w:sz w:val=\"" + size
                + "\"/><w:szCs w:val=\"" + size + "\"/></w:rPr></w:style>";
    }
}
