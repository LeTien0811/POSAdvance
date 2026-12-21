package com.posadvance.platform.order.internal.service;

import java.io.BufferedWriter;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Standalone OOXML writer. Callers supply already-authorized rows; the writer adds no data. */
public final class TaxSalesWorkbook {
    private static final String MAIN = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
    private static final String PACKAGE = "http://schemas.openxmlformats.org/package/2006/";
    private static final String DOCUMENT = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
    private static final String TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.";
    private static final List<String> SHEETS = List.of("Tổng hợp", "Chi tiết", "Cần đối chiếu");
    private static final int MAX_ROWS = 1_048_576;
    private static final int MAX_COLUMNS = 16_384;
    private static final int MAX_CELL_CHARACTERS = 32_767;

    static final int TITLE = 2, BAND = 3, NOTE = 4, MONEY = 5, RATE = 6, NET_MONEY = 7, NET_LABEL = 8;
    record StyledCell(Object value, int style) {}
    record Layout(int freezeRows, int headerRow, int filterEndRow, List<Integer> widths, List<String> merges) {}

    private TaxSalesWorkbook() {}

    /**
     * Rows are emitted in caller order, first row is treated as the header.
     * Supported cell values: null (blank), String (literal), BigDecimal, Integer and Long.
     */
    public static byte[] write(List<? extends List<?>> summary, List<? extends List<?>> details,
                               List<? extends List<?>> exceptions) {
        return write(summary, details, exceptions, null);
    }

    static byte[] write(List<? extends List<?>> summary, List<? extends List<?>> details,
                        List<? extends List<?>> exceptions, List<Layout> layouts) {
        try {
            var out = new ByteArrayOutputStream();
            try (var zip = new ZipOutputStream(out, StandardCharsets.UTF_8)) {
                var types = new StringBuilder("<Types xmlns=\"").append(PACKAGE).append("content-types\">")
                        .append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>")
                        .append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>")
                        .append(override("workbook.xml", "sheet.main"))
                        .append(override("styles.xml", "styles"));
                var workbook = new StringBuilder("<workbook xmlns=\"").append(MAIN).append("\" xmlns:r=\"")
                        .append(DOCUMENT).append("\"><bookViews><workbookView/></bookViews><sheets>");
                var relations = new StringBuilder(relationships());
                for (int i = 1; i <= SHEETS.size(); i++) {
                    String file = sheetPath(i);
                    types.append(override(file, "worksheet"));
                    workbook.append("<sheet name=\"").append(SHEETS.get(i - 1)).append("\" sheetId=\"")
                            .append(i).append("\" r:id=\"rId").append(i).append("\"/>");
                    relations.append(relationship(i, "worksheet", file));
                }
                put(zip, "[Content_Types].xml", types.append("</Types>").toString());
                put(zip, "_rels/.rels", relationships()
                        + relationship(1, "officeDocument", "xl/workbook.xml") + "</Relationships>");
                put(zip, "xl/workbook.xml", workbook.append("</sheets></workbook>").toString());
                put(zip, "xl/_rels/workbook.xml.rels", relations.append(relationship(4, "styles", "styles.xml"))
                        .append("</Relationships>").toString());
                put(zip, "xl/styles.xml", styles());
                worksheet(zip, 1, summary, layouts == null ? null : layouts.get(0));
                worksheet(zip, 2, details, layouts == null ? null : layouts.get(1));
                worksheet(zip, 3, exceptions, layouts == null ? null : layouts.get(2));
            }
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot create tax sales workbook", ex);
        }
    }

    private static String sheetPath(int index) {
        return "worksheets/sheet" + index + ".xml";
    }

    private static String override(String path, String type) {
        return "<Override PartName=\"/xl/" + path + "\" ContentType=\"" + TYPE + type + "+xml\"/>";
    }

    private static String relationships() {
        return "<Relationships xmlns=\"" + PACKAGE + "relationships\">";
    }

    private static String relationship(int id, String type, String target) {
        return "<Relationship Id=\"rId" + id + "\" Type=\"" + DOCUMENT + "/" + type + "\" Target=\"" + target + "\"/>";
    }

    private static void put(ZipOutputStream zip, String path, String xml) throws IOException {
        zip.putNextEntry(new ZipEntry(path));
        zip.write(xml.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static String styles() {
        return "<styleSheet xmlns=\"" + MAIN + "\">"
                + "<numFmts count=\"2\"><numFmt numFmtId=\"164\" formatCode=\"#,##0.####;[Red]-#,##0.####;0\"/>"
                + "<numFmt numFmtId=\"165\" formatCode=\"0.##%\"/></numFmts>"
                + "<fonts count=\"5\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font>"
                + "<font><b/><sz val=\"11\"/><color rgb=\"FFFFFFFF\"/><name val=\"Calibri\"/></font>"
                + "<font><b/><sz val=\"15\"/><color rgb=\"FFFFFFFF\"/><name val=\"Calibri\"/></font>"
                + "<font><b/><sz val=\"11\"/><color rgb=\"FF205346\"/><name val=\"Calibri\"/></font>"
                + "<font><i/><sz val=\"11\"/><color rgb=\"FF466258\"/><name val=\"Calibri\"/></font></fonts>"
                + "<fills count=\"5\"><fill><patternFill patternType=\"none\"/></fill>"
                + "<fill><patternFill patternType=\"gray125\"/></fill>"
                + fill("FF28554A") + fill("FFE3F0EA") + fill("FFF1F6F3") + "</fills>"
                + "<borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders>"
                + "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>"
                + "<cellXfs count=\"9\">"
                + xf(0, 0, 0, false) + xf(0, 1, 2, true) + xf(0, 2, 2, false)
                + xf(0, 3, 3, false) + xf(0, 4, 4, true)
                + xf(164, 0, 0, false) + xf(165, 0, 0, false) + xf(164, 3, 3, false) + xf(0, 3, 3, false)
                + "</cellXfs><cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles>"
                + "</styleSheet>";
    }

    private static String fill(String rgb) {
        return "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"" + rgb
                + "\"/><bgColor indexed=\"64\"/></patternFill></fill>";
    }

    private static String xf(int format, int font, int fill, boolean wrap) {
        return "<xf numFmtId=\"" + format + "\" fontId=\"" + font + "\" fillId=\"" + fill
                + "\" borderId=\"0\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\""
                + (format == 0 ? "" : " applyNumberFormat=\"1\"")
                + (wrap ? " applyAlignment=\"1\"><alignment vertical=\"center\" wrapText=\"1\"/></xf>" : "/>");
    }

    private static void worksheet(ZipOutputStream zip, int index, List<? extends List<?>> rows, Layout layout) throws IOException {
        if (rows.size() > MAX_ROWS) throw new IllegalArgumentException("Too many worksheet rows");
        zip.putNextEntry(new ZipEntry("xl/" + sheetPath(index)));
        var writer = new BufferedWriter(new OutputStreamWriter(zip, StandardCharsets.UTF_8));
        writer.write("<worksheet xmlns=\"" + MAIN + "\"><sheetViews><sheetView workbookViewId=\"0\">");
        int freeze = layout == null ? (rows.isEmpty() ? 0 : 1) : layout.freezeRows();
        if (freeze > 0) {
            String topLeft = "A" + (freeze + 1);
            writer.write("<pane ySplit=\"" + freeze + "\" topLeftCell=\"" + topLeft
                    + "\" activePane=\"bottomLeft\" state=\"frozen\"/>"
                    + "<selection pane=\"bottomLeft\" activeCell=\"" + topLeft + "\" sqref=\"" + topLeft + "\"/>");
        }
        writer.write("</sheetView></sheetViews><sheetFormatPr defaultRowHeight=\"15\"/>");
        int headerRow = layout == null ? 1 : layout.headerRow();
        int headerColumns = headerRow >= 1 && headerRow <= rows.size() ? rows.get(headerRow - 1).size() : 0;
        if (headerColumns > MAX_COLUMNS) throw new IllegalArgumentException("Too many worksheet columns");
        if (layout != null) {
            writer.write("<cols>");
            for (int i = 0; i < layout.widths().size(); i++) {
                int col = i + 1;
                writer.write("<col min=\"" + col + "\" max=\"" + col + "\" width=\""
                        + layout.widths().get(i) + "\" customWidth=\"1\"/>");
            }
            writer.write("</cols>");
        } else if (headerColumns > 0) {
            writer.write("<cols><col min=\"1\" max=\"" + headerColumns + "\" width=\"23\" customWidth=\"1\"/></cols>");
        }
        var mergedBands = new java.util.HashMap<Integer, Integer>();
        if (layout != null) {
            for (String merge : layout.merges()) {
                // Every full-width strip in these fixed workbook layouts starts at column A.
                String last = columnName(layout.widths().size());
                var match = java.util.regex.Pattern.compile("A([0-9]+):" + last + "\\1").matcher(merge);
                if (match.matches()) mergedBands.put(Integer.parseInt(match.group(1)), layout.widths().size());
            }
        }
        writer.write("<sheetData>");
        int number = 0;
        for (var row : rows) {
            if (row.size() > MAX_COLUMNS) throw new IllegalArgumentException("Too many worksheet columns");
            number++;
            var xml = new StringBuilder("<row r=\"").append(number).append('"');
            if (layout != null && (number == 1 || number == 2 || number == headerRow)) {
                xml.append(" ht=\"28\" customHeight=\"1\"");
            }
            xml.append('>');
            int bandWidth = mergedBands.getOrDefault(number, 0);
            int bandStyle = !row.isEmpty() && row.getFirst() instanceof StyledCell band ? band.style() : 0;
            for (int col = 0; col < Math.max(row.size(), bandWidth); col++) {
                Object value = col < row.size() ? row.get(col) : null;
                int style = number == headerRow ? 1 : 0;
                if (value instanceof StyledCell styled) {
                    style = styled.style();
                    value = styled.value();
                }
                if (value == null) {
                    if (bandStyle > 0 && col < bandWidth) xml.append("<c r=\"").append(columnName(col + 1))
                            .append(number).append("\" s=\"").append(bandStyle).append("\"/>");
                    continue;
                }
                xml.append("<c r=\"").append(columnName(col + 1)).append(number).append('"');
                if (style > 0) xml.append(" s=\"").append(style).append('"');
                if (value instanceof String str) {
                    xml.append(" t=\"inlineStr\"><is><t xml:space=\"preserve\">");
                    text(xml, str);
                    xml.append("</t></is></c>");
                } else if (value instanceof BigDecimal decimal) {
                    xml.append(" t=\"n\"><v>").append(decimal.toPlainString()).append("</v></c>");
                } else if (value instanceof Integer || value instanceof Long) {
                    xml.append(" t=\"n\"><v>").append(value).append("</v></c>");
                } else {
                    throw new IllegalArgumentException("Unsupported worksheet cell type");
                }
            }
            writer.write(xml.append("</row>").toString());
        }
        writer.write("</sheetData>");
        int filterEnd = layout == null ? number : layout.filterEndRow();
        if (headerColumns > 0 && (layout == null ? filterEnd > headerRow : filterEnd >= headerRow)) {
            writer.write("<autoFilter ref=\"A" + headerRow + ":" + columnName(headerColumns) + filterEnd + "\"/>");
        }
        if (layout != null && !layout.merges().isEmpty()) {
            writer.write("<mergeCells count=\"" + layout.merges().size() + "\">");
            for (String range : layout.merges()) writer.write("<mergeCell ref=\"" + range + "\"/>");
            writer.write("</mergeCells>");
        }
        writer.write("</worksheet>");
        writer.flush(); // Closing the writer would close the whole workbook package.
        zip.closeEntry();
    }

    private static String columnName(int col) {
        var name = new StringBuilder(3);
        while (col > 0) {
            col--;
            name.append((char) ('A' + col % 26));
            col /= 26;
        }
        return name.reverse().toString();
    }

    private static void text(StringBuilder xml, String value) {
        if (value.length() > MAX_CELL_CHARACTERS) throw new IllegalArgumentException("Worksheet cell text too long");
        for (int i = 0; i < value.length();) {
            int cp = value.codePointAt(i);
            if (cp == '_' && looksLikeEscapedCodepoint(value, i)) {
                // OOXML reserves _xNNNN_; encode its leading underscore to keep this literal text.
                xml.append("_x005F_");
            } else {
                switch (cp) {
                    case '&' -> xml.append("&amp;");
                    case '<' -> xml.append("&lt;");
                    case '>' -> xml.append("&gt;");
                    case '\r' -> xml.append("&#13;");
                    case '\t', '\n' -> xml.appendCodePoint(cp);
                    default -> xml.appendCodePoint((cp >= 0x20 && cp <= 0xD7FF)
                            || (cp >= 0xE000 && cp <= 0xFFFD) || cp >= 0x10000 ? cp : 0xFFFD);
                }
            }
            i += Character.charCount(cp);
        }
    }

    private static boolean looksLikeEscapedCodepoint(String value, int start) {
        if (start + 6 >= value.length() || value.charAt(start + 1) != 'x' || value.charAt(start + 6) != '_') return false;
        for (int i = start + 2; i < start + 6; i++) {
            char ch = value.charAt(i);
            if (!((ch >= '0' && ch <= '9') || (ch >= 'A' && ch <= 'F') || (ch >= 'a' && ch <= 'f'))) return false;
        }
        return true;
    }
}
