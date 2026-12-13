package com.posadvance.platform.finance.internal.shift;

import org.springframework.stereotype.Component;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.math.BigDecimal;
import java.util.*;
import java.util.zip.*;
import org.w3c.dom.*;

/**
 * Restricted OOXML count form: no formulas, macros, external links or arbitrary
 * sheets.
 */
@Component
public class CashCountWorkbook {
    public record Count(BigDecimal amount, String reason) {
    }

    public byte[] export(CashShiftView shift, byte[] template, UUID templateVersionId, UUID usageId) {
        var cells = new LinkedHashMap<>(com.posadvance.platform.common.files.SafeXlsx.cells(template));
        for (var ref : new ArrayList<>(cells.keySet()))
            if (ref.matches("[A-D][0-9]+") && Integer.parseInt(ref.substring(1)) >= 9)
                cells.put(ref, "");
        cells.putAll(immutable(shift));
        cells.put("B6", shift.counted() == null ? "" : shift.counted().toPlainString());
        cells.put("B7", shift.countReason() == null ? "" : shift.countReason());
        cells.put("C2", "TemplateVersion");
        cells.put("D2", templateVersionId.toString());
        cells.put("C3", "ExportUsage");
        cells.put("D3", usageId.toString());
        return com.posadvance.platform.common.files.SafeXlsx.overlay(template, cells);
    }

    public byte[] export(CashShiftView shift) {
        try {
            var out = new ByteArrayOutputStream();
            try (var zip = new ZipOutputStream(out, StandardCharsets.UTF_8)) {
                put(zip, "[Content_Types].xml",
                        "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/><Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/></Types>");
                put(zip, "_rels/.rels",
                        "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>");
                put(zip, "xl/workbook.xml",
                        "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets><sheet name=\"KiemTien\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>");
                put(zip, "xl/_rels/workbook.xml.rels",
                        "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/></Relationships>");
                var cells = immutable(shift);
                cells.put("B6", shift.counted() == null ? "" : shift.counted().toPlainString());
                cells.put("B7", shift.countReason() == null ? "" : shift.countReason());
                var sheet = new StringBuilder(
                        "<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>");
                // Each row is emitted once in numerical order, preserving valid Excel row/cell
                // coordinates.
                var rows = new TreeMap<Integer, List<String>>();
                for (var ref : cells.keySet())
                    rows.computeIfAbsent(Integer.parseInt(ref.replaceAll("[A-Z]", "")), x -> new ArrayList<>())
                            .add(ref);
                for (var row : rows.entrySet()) {
                    sheet.append("<row r=\"").append(row.getKey()).append("\">");
                    row.getValue().sort(Comparator.naturalOrder());
                    for (var ref : row.getValue())
                        sheet.append("<c r=\"").append(ref).append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                                .append(xml(cells.get(ref))).append("</t></is></c>");
                    sheet.append("</row>");
                }
                sheet.append(
                        "</sheetData><printOptions horizontalCentered=\"1\"/><pageSetup orientation=\"landscape\" paperSize=\"9\"/></worksheet>");
                put(zip, "xl/worksheets/sheet1.xml", sheet.toString());
            }
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Workbook generation failed", ex);
        }
    }

    public Count read(byte[] bytes, CashShiftView shift) {
        var values = com.posadvance.platform.common.files.SafeXlsx.cells(bytes);
        var expected = immutable(shift);
        for (var x : expected.entrySet())
            if (!x.getValue().equals(values.getOrDefault(x.getKey(), "")))
                throw CashShiftService.conflict("Mẫu ca, phiên bản hoặc dữ liệu giao dịch đã bị thay đổi");
        for (var x : values.entrySet())
            if (!expected.containsKey(x.getKey()) && !Set.of("B6", "B7").contains(x.getKey())
                    && !x.getValue().isBlank())
                throw CashShiftService.bad("Chỉ sửa tiền đếm B6 và lý do B7");
        String amount = values.getOrDefault("B6", "");
        if (!amount.matches("[0-9]{1,15}(\\.[0-9]{1,4})?"))
            throw CashShiftService.bad("Tiền đếm phải là số không âm tối đa 4 chữ số thập phân");
        String reason = values.getOrDefault("B7", "");
        if (reason.isBlank() || reason.length() > 1000)
            throw CashShiftService.bad("Thiếu lý do kiểm đếm");
        return new Count(new BigDecimal(amount), reason);
    }

    public Count readIssued(byte[] bytes, CashShiftView shift, byte[] issued) {
        var values = com.posadvance.platform.common.files.SafeXlsx.cells(bytes);
        var original = com.posadvance.platform.common.files.SafeXlsx.cells(issued);
        for (var entry : original.entrySet())
            if (!Set.of("B6", "B7").contains(entry.getKey())
                    && !entry.getValue().equals(values.getOrDefault(entry.getKey(), "")))
                throw CashShiftService.conflict("Mẫu phát hành đã bị sửa ngoài ô kiểm đếm");
        for (var entry : values.entrySet())
            if (!original.containsKey(entry.getKey()) && !entry.getValue().isBlank())
                throw CashShiftService.bad("Workbook có ô mới không được phép");
        var canonical = immutable(shift);
        for (var entry : canonical.entrySet())
            if (!entry.getValue().equals(values.getOrDefault(entry.getKey(), "")))
                throw CashShiftService.conflict("Snapshot/phiên bản đã thay đổi");
        var count = values.getOrDefault("B6", "");
        var reason = values.getOrDefault("B7", "");
        if (!count.matches("[0-9]{1,15}(\\.[0-9]{1,4})?") || reason.isBlank() || reason.length() > 1000)
            throw CashShiftService.bad("Số đếm/lý do không hợp lệ");
        return new Count(new BigDecimal(count), reason);
    }

    private static Map<String, String> immutable(CashShiftView s) {
        var m = new LinkedHashMap<String, String>();
        String[] labels = { "Ca", "Merchant", "Store", "Cashier", "Revision/Hash", "Tiền đếm thực tế (chỉ sửa B6)",
                "Lý do (chỉ sửa B7)" };
        for (int i = 0; i < labels.length; i++)
            m.put("A" + (i + 1), labels[i]);
        m.put("B1", s.id().toString());
        m.put("B2", s.merchantId());
        m.put("B3", s.storeId());
        m.put("B4", s.cashierId());
        m.put("B5", s.revision() + ":" + s.evidenceHash());
        m.put("A8", "Tiền CASH dự kiến");
        m.put("B8", s.expected().toPlainString());
        m.put("C1", "Ngày/múi giờ");
        m.put("D1", s.businessDate() + "/" + s.zoneId());
        m.put("A9", "ReceiptId");
        m.put("B9", "PaymentId");
        m.put("C9", "OrderId");
        m.put("D9", "Tiền CASH theo snapshot");
        int n = 10;
        for (var r : s.transactions()) {
            m.put("A" + n, r.id().toString());
            m.put("B" + n, r.paymentId().toString());
            m.put("C" + n, r.orderId());
            m.put("D" + n, r.amount().toPlainString());
            n++;
        }
        if (s.cashPosition()!=null) {
            var p=s.cashPosition();
            String[] labels2={"Opening float","Cash sales","Authorized cash in","Cash refunds","Other cash out","Cash transfers out","Currency"};
            String[] values={p.openingCashFloat().toPlainString(),p.cashSales().toPlainString(),p.authorizedCashIn().toPlainString(),p.cashRefunds().toPlainString(),p.otherCashOut().toPlainString(),p.cashTransfersOut().toPlainString(),p.currencyCode()==null?"":p.currencyCode()};
            for(int i=0;i<labels2.length;i++){m.put("E"+(i+1),labels2[i]);m.put("F"+(i+1),values[i]);}
            for(var e:p.entries()) {
                m.put("A"+n,e.id().toString());m.put("B"+n,e.kind());m.put("C"+n,e.sourceKey());
                boolean debit=Set.of("REFUND_CASH_OUT","OTHER_CASH_OUT","CASH_TRANSFER_OUT").contains(e.kind());
                m.put("D"+n,(debit?e.amount().negate():e.amount()).toPlainString());n++;
            }
        }
        return m;
    }

    private static void put(ZipOutputStream zip, String name, String body) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(body.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static String xml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'",
                "&apos;");
    }
}
