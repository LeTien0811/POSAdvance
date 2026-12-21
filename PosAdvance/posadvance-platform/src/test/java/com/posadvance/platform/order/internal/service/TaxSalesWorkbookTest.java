package com.posadvance.platform.order.internal.service;

import com.posadvance.platform.order.internal.dto.response.TaxAggregationResponse;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipInputStream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class TaxSalesWorkbookTest {
    @Test
    void packagesThreeNamedSheetsWithInternalRelationshipsOnly() throws Exception {
        var sheets = entries(TaxSalesWorkbook.write(
                List.of(List.of("Chỉ tiêu", "Số tiền"), List.of("Doanh thu", new BigDecimal("12.30"))),
                List.of(List.of("Đơn hàng")), List.of(List.of("Lý do"))));
        assertThat(sheets.keySet()).containsExactly("[Content_Types].xml", "_rels/.rels", "xl/workbook.xml",
                "xl/_rels/workbook.xml.rels", "xl/styles.xml", "xl/worksheets/sheet1.xml",
                "xl/worksheets/sheet2.xml", "xl/worksheets/sheet3.xml");
        var workbook = sheets.get("xl/workbook.xml");
        assertThat(element(workbook, "sheet", 0).getAttribute("name")).isEqualTo("Tổng hợp");
        assertThat(element(workbook, "sheet", 1).getAttribute("name")).isEqualTo("Chi tiết");
        assertThat(element(workbook, "sheet", 2).getAttribute("name")).isEqualTo("Cần đối chiếu");
        var rels = sheets.get("xl/_rels/workbook.xml.rels");
        for (int i = 0; i < 4; i++) {
            Element relation = element(rels, "Relationship", i);
            assertThat(relation.hasAttribute("TargetMode")).isFalse();
            assertThat(sheets).containsKey("xl/" + relation.getAttribute("Target"));
        }
    }

    @Test
    void writesNumericValuesAndPreservesOrderAndBlankCellCoordinates() throws Exception {
        var sheets = entries(TaxSalesWorkbook.write(List.of(), List.of(List.of("Dòng", "Tiền", "Số lần"),
                Arrays.asList("một", null, 0L), List.of("hai", new BigDecimal("123.4500"), -2)),
                List.of()));
        var detail = sheets.get("xl/worksheets/sheet2.xml");
        assertThat(element(detail, "row", 1).getAttribute("r")).isEqualTo("2");
        assertThat(element(detail, "row", 2).getAttribute("r")).isEqualTo("3");
        assertThat(element(detail, "c", 4).getAttribute("r")).isEqualTo("C2");
        assertThat(element(detail, "c", 4).getAttribute("t")).isEqualTo("n");
        assertThat(element(detail, "c", 4).getTextContent()).isEqualTo("0");
        assertThat(element(detail, "c", 6).getAttribute("r")).isEqualTo("B3");
        assertThat(element(detail, "c", 6).getAttribute("t")).isEqualTo("n");
        assertThat(element(detail, "c", 6).getTextContent()).isEqualTo("123.4500");
        assertThat(element(detail, "c", 7).getTextContent()).isEqualTo("-2");
        assertThat(element(detail, "autoFilter", 0).getAttribute("ref")).isEqualTo("A1:C3");
        assertThat(element(detail, "pane", 0).getAttribute("state")).isEqualTo("frozen");
    }

    @Test
    void sanitizesControlsAndKeepsVietnameseFormulaLikeTextLiteral() throws Exception {
        String literal = "=Đối chiếu <>& \"khách\" 🙂 " + (char) 1 + " _x0041_";
        var sheets = entries(TaxSalesWorkbook.write(List.of(List.of("Nhãn"), List.of(literal)),
                List.of(List.of("Đơn hàng")), List.of(List.of("Lý do"))));
        var summary = sheets.get("xl/worksheets/sheet1.xml");
        assertThat(element(summary, "c", 1).getAttribute("t")).isEqualTo("inlineStr");
        assertThat(element(summary, "c", 1).getTextContent())
                .isEqualTo("=Đối chiếu <>& \"khách\" 🙂 � _x005F_x0041_");
        assertThat(summary.getElementsByTagNameNS("*", "f").getLength()).isZero();
        assertThat(summary.getElementsByTagNameNS("*", "hyperlink").getLength()).isZero();
    }

    @Test
    void keepsHeaderOnlySheetAndRejectsUnsupportedCellTypes() throws Exception {
        var sheets = entries(TaxSalesWorkbook.write(List.of(), List.of(List.of("Số đơn")), List.of()));
        var detail = sheets.get("xl/worksheets/sheet2.xml");
        assertThat(detail.getElementsByTagNameNS("*", "row").getLength()).isEqualTo(1);
        assertThat(detail.getElementsByTagNameNS("*", "autoFilter").getLength()).isZero();
        assertThat(element(detail, "t", 0).getTextContent()).isEqualTo("Số đơn");
        assertThatIllegalArgumentException().isThrownBy(() ->
                TaxSalesWorkbook.write(List.of(List.of(2.0)), List.of(), List.of()));
    }

    @Test
    void rendersV3FromReportWithSignedReductionsOneNetAndReadableVietnamTime() throws Exception {
        var data = entries(TaxSalesReportWorkbook.write(report(1),
                List.of(new SalesTaxReportQueries.Detail("SALE","2025-03-15T02:00:01Z","ORD-X",null,"store-x",
                        "TAXABLE_RATE","VAT_10",bd("100.1234"),bd("10.0123"),bd("110.1357"))),
                List.of(new SalesTaxReportQueries.Detail("RETURN","2025-03-15T09:01:02+07:00","ORD-X","RET-X",
                        "store-x",null,null,bd("-50.1234"),bd("-5.0123"),bd("-55.1357"))),
                List.of(new SalesTaxReportQueries.ExceptionRow("old","ORD-OLD","MISSING_TAX_POINT",null)),
                Map.of("store-x", "Cửa hàng xanh")));
        var summary = data.get("xl/worksheets/sheet1.xml");
        var detail = data.get("xl/worksheets/sheet2.xml");
        var issues = data.get("xl/worksheets/sheet3.xml");
        assertThat(cell(summary,"A1").getTextContent()).endsWith("2025-03");
        assertThat(cell(summary,"B5").getTextContent()).isEqualTo("Chuỗi kiểm thử");
        assertThat(cell(summary,"G7").getTextContent()).isEqualTo("15/03/2025 16:00:00 (+07)");
        assertThat(cell(summary,"E12").getTextContent()).isEqualTo("-55.1357");
        assertThat(cell(summary,"E13").getTextContent()).isEqualTo("55.0000");
        assertThat(cell(summary,"E15").getTextContent()).isEqualTo("-5.0123");
        assertThat(cell(summary,"E16").getTextContent()).isEqualTo("5.0000");
        assertThat(cell(summary,"C21").getAttribute("s")).isEqualTo("6");
        assertThat(cell(detail,"B5").getTextContent()).isEqualTo("15/03/2025 09:00:01");
        assertThat(cell(detail,"D5").getTextContent()).isEqualTo("—");
        assertThat(cell(detail,"E5").getTextContent()).isEqualTo("Cửa hàng xanh");
        assertThat(cell(detail,"F6").getTextContent()).isEqualTo("—");
        assertThat(cell(detail,"H6").getTextContent()).isEqualTo("-50.1234");
        assertThat(cell(detail,"J6").getTextContent()).isEqualTo("-55.1357");
        assertThat(cell(detail,"J6").getAttribute("t")).isEqualTo("n");
        assertThat(cell(detail,"A7").getTextContent()).contains("2 dòng: 1 bán ra, 1 giảm trừ");
        assertThat(cell(detail,"H7").getTextContent()).isEqualTo("50.0000");
        assertThat(cell(detail,"I7").getTextContent()).isEqualTo("5.0000");
        assertThat(cell(detail,"J7").getTextContent()).isEqualTo("55.0000");
        assertThat(element(detail,"autoFilter",0).getAttribute("ref")).isEqualTo("A4:K6");
        assertThat(cell(issues,"A5").getTextContent()).isEqualTo("ORD-OLD");
        assertThat(cell(issues,"C5")).isNull();
    }

    @Test
    void v3EmptyPeriodShowsZeroTotalsAndExplicitNoExceptions() throws Exception {
        var data = entries(TaxSalesReportWorkbook.write(report(0), List.of(), List.of(), List.of(), Map.of()));
        var detail = data.get("xl/worksheets/sheet2.xml");
        var issues = data.get("xl/worksheets/sheet3.xml");
        assertThat(cell(detail,"A5").getTextContent()).contains("0 dòng: 0 bán ra, 0 giảm trừ");
        assertThat(cell(detail,"J5").getTextContent()).isEqualTo("0");
        assertThat(cell(detail,"J5").getAttribute("t")).isEqualTo("n");
        assertThat(element(detail,"autoFilter",0).getAttribute("ref")).isEqualTo("A4:K4");
        assertThat(cell(issues,"A5").getTextContent()).contains("Không có chứng từ ngoại lệ", "2025-03");
    }

    @Test
    void formatsMixedWorkbookAcrossAllSheetsWithoutChangingAmountsOrMethods() throws Exception {
        var data = entries(renderMix(true,true));
        var summary = data.get("xl/worksheets/sheet1.xml");
        var detail = data.get("xl/worksheets/sheet2.xml");
        var review = data.get("xl/worksheets/sheet3.xml");
        var styles = data.get("xl/styles.xml");
        assertThat(width(detail, 3)).isEqualTo("30");
        assertThat(width(detail, 4)).isEqualTo("24");
        assertThat(width(detail, 11)).isEqualTo("24");
        assertThat(width(detail, 13)).isEqualTo("26");
        for (int c : List.of(8,9,10,12)) assertThat(width(detail,c)).isEqualTo("18");
        assertThat(width(summary,9)).isNotEmpty();
        assertThat(width(review,3)).isEqualTo("18");
        assertThat(element(detail,"autoFilter",0).getAttribute("ref")).isEqualTo("A4:M7");
        assertThat(element(detail,"pane",0).getAttribute("topLeftCell")).isEqualTo("A5");
        for (var sheet : List.of(summary,review)) {
            assertThat(element(sheet,"autoFilter",0)).isNull();
            assertThat(element(sheet,"pane",0)).isNull();
        }
        assertThat(cell(summary,"A20").getAttribute("s")).isEqualTo("1");
        assertThat(cell(detail,"M4").getAttribute("s")).isEqualTo("1");
        assertThat(cell(review,"C4").getAttribute("s")).isEqualTo("1");
        assertThat(element(styles,"font",1).getElementsByTagNameNS("*","b").getLength()).isEqualTo(1);
        assertThat(((Element)element(styles,"font",1).getElementsByTagNameNS("*","color").item(0))
                .getAttribute("rgb")).isEqualTo("FFFFFFFF");
        assertThat(element(styles,"fgColor",0).getAttribute("rgb")).isEqualTo("FF28554A");
        for (String range : List.of("A1:I1","A2:I2","A4:I4","A9:I9","A19:I19","A23:I23")) {
            assertThat(mergeRefs(summary)).contains(range);
        }
        assertThat(mergeRefs(detail)).contains("A1:M1","A2:M2");
        assertThat(mergeRefs(review)).contains("A1:C1","A2:C2");
        assertThat(cell(summary,"I23").getAttribute("s")).isEqualTo(cell(summary,"A23").getAttribute("s"));
        assertThat(cell(detail,"M2").getAttribute("s")).isEqualTo(cell(detail,"A2").getAttribute("s"));
        assertThat(cell(detail,"I5").getTextContent()).isEqualTo("-5.0123");
        assertThat(cell(detail,"B5").getTextContent()).isEqualTo("15/03/2025 09:01:02");
        assertThat(cell(detail,"M6").getTextContent()).isEqualTo("RULE-FIXTURE-v1");
        assertThat(cell(review,"C5")).isNull();
        assertThat(element(styles,"numFmt",0).getAttribute("formatCode")).contains("[Red]");
        for (var sheet : List.of(summary,detail,review)) assertThat(element(sheet,"f",0)).isNull();
    }

    @Test
    void formatsDirectOnlySectionAndHeaderOnlyFilterWhenNoDetail() throws Exception {
        var data = entries(renderMix(false,false));
        var summary = data.get("xl/worksheets/sheet1.xml");
        var detail = data.get("xl/worksheets/sheet2.xml");
        assertThat(cell(summary,"A10").getTextContent()).isEqualTo("TRỰC TIẾP TRÊN DOANH THU (VND)");
        assertThat(mergeRefs(summary)).contains("A10:I10").doesNotContain("A23:I23");
        assertThat(element(detail,"autoFilter",0).getAttribute("ref")).isEqualTo("A4:M4");
    }

    static byte[] renderMix(boolean credit, boolean detailRows) {
        BigDecimal z=BigDecimal.ZERO;
        var totals=credit ? new TaxAggregationResponse.Totals(z,z,z,z,z,0,1,
                bd("55.1357"),bd("5.0123"),bd("50.1234"),bd("-5.0123"),bd("-55.1357"))
                : new TaxAggregationResponse.Totals(z,z,z,z,z,0,0,z,z,z,z,z);
        var direct=new TaxAggregationResponse.DirectTurnover(bd("100.1234"),bd("3.0037"),
                bd("10.1234"),bd("0.3037"),bd("90.0000"),bd("2.7000"),1,1);
        var r=new TaxAggregationResponse("synthetic","2025-03","MONTH","2025-03-01","2025-04-01","DRAFT",
                "SNAPSHOT","MISSING",List.of(),totals,null,"Chuỗi thử nghiệm","MONTHLY","DIRECT_METHOD",
                "Asia/Ho_Chi_Minh","IN_PROGRESS","2025-03-15T09:00:00Z",
                "Từ 01/03/2025 đến trước 01/04/2025",detailRows?1:0,credit,direct);
        var creditReturn=new SalesTaxReportQueries.Detail("RETURN","2025-03-15T09:01:02+07:00","ORD-TEST-CREDIT","RET-TEST-C",
                "store-test",null,null,bd("-50.1234"),bd("-5.0123"),bd("-55.1357"));
        var directSale=new SalesTaxReportQueries.DirectDetail("Bán","2025-03-15T08:00:00+07:00","ORD-TEST-DIRECT",null,
                "store-test","Bán hàng","RULE-FIXTURE-v1",bd("100.1234"),bd("3.0037"));
        var directReturn=new SalesTaxReportQueries.DirectDetail("Giảm trừ","2025-03-15T10:00:00+07:00",
                "ORD-TEST-DIRECT","RET-TEST-D","store-test","Bán hàng","RULE-FIXTURE-v1",bd("-10.1234"),bd("-0.3037"));
        return TaxSalesReportWorkbook.write(r,List.of(),credit && detailRows ? List.of(creditReturn) : List.of(),
                detailRows ? List.of(new SalesTaxReportQueries.ExceptionRow("synthetic","ORD-TEST-EXCEPTION","MISSING_TAX_POINT",null)) : List.of(),
                Map.of("store-test","Cửa hàng giả lập"),detailRows ? List.of(directSale) : List.of(),
                detailRows ? List.of(directReturn) : List.of());
    }

    private static String width(Document doc, int column) {
        return element(doc,"col",column-1).getAttribute("width");
    }

    private static List<String> mergeRefs(Document doc) {
        var out=new java.util.ArrayList<String>();
        var nodes=doc.getElementsByTagNameNS("*","mergeCell");
        for (int i=0;i<nodes.getLength();i++) out.add(((Element)nodes.item(i)).getAttribute("ref"));
        return out;
    }

    private static TaxAggregationResponse report(int issueCount) {
        boolean testAmounts = issueCount != 0;
        BigDecimal z = BigDecimal.ZERO;
        return new TaxAggregationResponse("m","2025-03","MONTH","2025-03-01","2025-04-01","DRAFT",
                "SNAPSHOT","MISSING",testAmounts ? List.of(new TaxAggregationResponse.Classification("TAXABLE_RATE",
                "VAT_10",bd("0.1"),bd("100.1234"),bd("10.0123"),z,z,1,1,List.of())) : List.of(),
                testAmounts ? new TaxAggregationResponse.Totals(bd("100.1234"),bd("10.0123"),z,z,bd("110.1357"),1,1,
                bd("55.1357"),bd("5.0123"),bd("50.1234"),bd("5.0000"),bd("55.0000"))
                : new TaxAggregationResponse.Totals(z,z,z,z,z,0,0,z,z,z,z,z),
                null,"Chuỗi kiểm thử","MONTHLY","CREDIT_METHOD","Asia/Ho_Chi_Minh","IN_PROGRESS",
                "2025-03-15T09:00:00Z","Từ 01/03/2025 đến trước 01/04/2025",issueCount);
    }

    private static BigDecimal bd(String val) { return new BigDecimal(val); }

    private static Element cell(Document doc, String ref) {
        var cells = doc.getElementsByTagNameNS("*", "c");
        for (int i = 0; i < cells.getLength(); i++) {
            Element c = (Element) cells.item(i);
            if (ref.equals(c.getAttribute("r"))) return c;
        }
        return null;
    }

    private static Map<String, Document> entries(byte[] workbook) throws Exception {
        var factory = DocumentBuilderFactory.newDefaultInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        var result = new LinkedHashMap<String, Document>();
        try (var zip = new ZipInputStream(new ByteArrayInputStream(workbook), StandardCharsets.UTF_8)) {
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                var builder = factory.newDocumentBuilder();
                result.put(entry.getName(), builder.parse(new ByteArrayInputStream(zip.readAllBytes())));
            }
        }
        return result;
    }

    private static Element element(Document doc, String name, int index) {
        return (Element) doc.getElementsByTagNameNS("*", name).item(index);
    }
}
