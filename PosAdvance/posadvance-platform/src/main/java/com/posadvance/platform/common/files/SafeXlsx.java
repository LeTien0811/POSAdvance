package com.posadvance.platform.common.files;
import com.posadvance.platform.common.exception.BusinessException;
import org.springframework.http.HttpStatus;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import org.w3c.dom.*;
/** Bounded OOXML validation shared by Merchant template ownership and Finance count inputs. No Office execution. */
public final class SafeXlsx {
    private SafeXlsx() {}
    public static Map<String,String> cells(byte[] bytes) {
        if(bytes==null||bytes.length==0||bytes.length>262144)throw invalid("Workbook quá lớn hoặc rỗng");
        try {
            Map<String,byte[]> parts=new HashMap<>();int total=0;
            try(var zip=new ZipInputStream(new ByteArrayInputStream(bytes),StandardCharsets.UTF_8)) {
                ZipEntry entry;while((entry=zip.getNextEntry())!=null) {
                    String name=entry.getName();
                    if(parts.size()>=32 || name.contains("..") || name.startsWith("/") || name.contains("\\") || parts.containsKey(name) ||
                            !(Set.of("[Content_Types].xml","_rels/.rels","xl/workbook.xml","xl/_rels/workbook.xml.rels","xl/worksheets/sheet1.xml","xl/sharedStrings.xml","xl/styles.xml").contains(name)||name.startsWith("docProps/")||name.startsWith("xl/theme/")))throw invalid("Workbook có phần không được phép");
                    var out=new ByteArrayOutputStream();byte[] buffer=new byte[4096];int count;
                    while((count=zip.read(buffer))!=-1){total+=count;if(total>2097152)throw invalid("Workbook giải nén quá lớn");out.write(buffer,0,count);}parts.put(name,out.toByteArray());
                }
            }
            if(!parts.containsKey("xl/workbook.xml")||!parts.containsKey("xl/worksheets/sheet1.xml"))throw invalid("Không phải mẫu XLSX hợp lệ");
            for(var part:parts.entrySet())if(part.getKey().endsWith(".xml")){
                document(part.getValue());if(new String(part.getValue(),StandardCharsets.UTF_8).toLowerCase(Locale.ROOT).contains("macroenabled"))throw invalid("Không nhận workbook macro");
            }
            for(var part:parts.entrySet())if(part.getKey().endsWith(".rels")) {
                var links=document(part.getValue()).getElementsByTagNameNS("*","Relationship");
                for(int i=0;i<links.getLength();i++) {
                    var rel=(Element)links.item(i);String target=rel.getAttribute("Target"),type=rel.getAttribute("Type");
                    String kind=type.substring(type.lastIndexOf('/')+1);
                    if("External".equalsIgnoreCase(rel.getAttribute("TargetMode"))||target.isBlank()||target.contains(":")||target.startsWith("/")||target.contains("\\")||target.contains("..")||
                            !Set.of("officeDocument","worksheet","styles","sharedStrings","theme","core-properties","extended-properties","custom-properties").contains(kind))throw invalid("Không chấp nhận liên kết ngoài hoặc nội dung thực thi");
                }
            }
            if(document(parts.get("xl/workbook.xml")).getElementsByTagNameNS("*","sheet").getLength()!=1)throw invalid("Chỉ chấp nhận một sheet kiểm tiền");
            var strings=new ArrayList<String>();if(parts.containsKey("xl/sharedStrings.xml")){var nodes=document(parts.get("xl/sharedStrings.xml")).getElementsByTagNameNS("*","si");for(int i=0;i<nodes.getLength();i++)strings.add(nodes.item(i).getTextContent());}
            var doc=document(parts.get("xl/worksheets/sheet1.xml"));if(doc.getElementsByTagNameNS("*","f").getLength()!=0)throw invalid("Không chấp nhận công thức Excel");
            var nodes=doc.getElementsByTagNameNS("*","c");var values=new HashMap<String,String>();
            for(int i=0;i<nodes.getLength();i++) {
                var cell=(Element)nodes.item(i);String ref=cell.getAttribute("r");if(!ref.matches("[A-Z]{1,3}[1-9][0-9]{0,4}") || values.containsKey(ref))throw invalid("Ô trùng hoặc không hợp lệ");
                if(!(cell.getParentNode() instanceof Element row)||!row.getAttribute("r").equals(ref.replaceAll("[A-Z]","")))throw invalid("Tọa độ ô không khớp dòng");
                String type=cell.getAttribute("t"),v="";
                if("inlineStr".equals(type)) {var text=cell.getElementsByTagNameNS("*","t");for(int j=0;j<text.getLength();j++)v+=text.item(j).getTextContent();}
                else {var n=cell.getElementsByTagNameNS("*","v");if(n.getLength()>0)v=n.item(0).getTextContent();if("s".equals(type))v=strings.get(Integer.parseInt(v));else if(!type.isEmpty()&&!"n".equals(type))throw invalid("Kiểu ô không được hỗ trợ");}
                values.put(ref,v);
            }
            if(doc.getElementsByTagNameNS("*","hyperlink").getLength()!=0)throw invalid("Không nhận hyperlink trong mẫu");
            return Map.copyOf(values);
        }catch(BusinessException ex){throw ex;}catch(Exception ex){throw invalid("Workbook không an toàn hoặc không đúng định dạng");}
    }
    public static Document document(byte[] bytes)throws Exception {
        var f=DocumentBuilderFactory.newInstance();f.setNamespaceAware(true);f.setAttribute("http://www.oracle.com/xml/jaxp/properties/maxElementDepth","64");f.setFeature(javax.xml.XMLConstants.FEATURE_SECURE_PROCESSING,true);f.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);f.setFeature("http://xml.org/sax/features/external-general-entities",false);f.setFeature("http://xml.org/sax/features/external-parameter-entities",false);f.setXIncludeAware(false);f.setExpandEntityReferences(false);return f.newDocumentBuilder().parse(new ByteArrayInputStream(bytes));
    }
    /** Preserve Merchant styling/layout, replace only server-owned canonical cells. */
    public static byte[] overlay(byte[] template,Map<String,String> values) {
        cells(template);
        try {
            Map<String,byte[]> parts=new LinkedHashMap<>();try(var in=new ZipInputStream(new ByteArrayInputStream(template),StandardCharsets.UTF_8)){ZipEntry e;while((e=in.getNextEntry())!=null)parts.put(e.getName(),in.readAllBytes());}
            var doc=document(parts.get("xl/worksheets/sheet1.xml"));String ns="http://schemas.openxmlformats.org/spreadsheetml/2006/main";
            var data=doc.getElementsByTagNameNS(ns,"sheetData");if(data.getLength()!=1)throw invalid("Thiếu sheetData");
            var holder=(Element)data.item(0);var rows=new TreeMap<Integer,Element>();var existing=doc.getElementsByTagNameNS(ns,"row");
            for(int i=0;i<existing.getLength();i++){var row=(Element)existing.item(i);rows.put(Integer.parseInt(row.getAttribute("r")),row);}
            for(var entry:values.entrySet()) {
                String ref=entry.getKey();int number=Integer.parseInt(ref.replaceAll("[A-Z]",""));var row=rows.get(number);
                if(row==null){row=doc.createElementNS(ns,"row");row.setAttribute("r",Integer.toString(number));rows.put(number,row);}
                Element cell=null;var children=row.getElementsByTagNameNS(ns,"c");for(int i=0;i<children.getLength();i++){var c=(Element)children.item(i);if(ref.equals(c.getAttribute("r"))){cell=c;break;}}
                if(cell==null){cell=doc.createElementNS(ns,"c");cell.setAttribute("r",ref);row.appendChild(cell);}
                while(cell.hasChildNodes())cell.removeChild(cell.getFirstChild());cell.setAttribute("t","inlineStr");var is=doc.createElementNS(ns,"is");var text=doc.createElementNS(ns,"t");text.setAttributeNS(javax.xml.XMLConstants.XML_NS_URI,"xml:space","preserve");text.setTextContent(entry.getValue());is.appendChild(text);cell.appendChild(is);
            }
            while(holder.hasChildNodes())holder.removeChild(holder.getFirstChild());for(var row:rows.values()){
                var cells=new ArrayList<Element>();var nodes=row.getElementsByTagNameNS(ns,"c");for(int i=0;i<nodes.getLength();i++)cells.add((Element)nodes.item(i));
                cells.sort(Comparator.comparingInt(c->{int n=0;for(char ch:c.getAttribute("r").replaceAll("[0-9]","").toCharArray())n=n*26+ch-'A'+1;return n;}));
                for(var c:cells)row.removeChild(c);for(var c:cells)row.appendChild(c);holder.appendChild(row);
            }
            var f=javax.xml.transform.TransformerFactory.newInstance();f.setFeature(javax.xml.XMLConstants.FEATURE_SECURE_PROCESSING,true);f.setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_DTD,"");f.setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_STYLESHEET,"");
            var serialized=new ByteArrayOutputStream();f.newTransformer().transform(new javax.xml.transform.dom.DOMSource(doc),new javax.xml.transform.stream.StreamResult(serialized));parts.put("xl/worksheets/sheet1.xml",serialized.toByteArray());
            var out=new ByteArrayOutputStream();try(var zip=new ZipOutputStream(out,StandardCharsets.UTF_8)){for(var p:parts.entrySet()){zip.putNextEntry(new ZipEntry(p.getKey()));zip.write(p.getValue());zip.closeEntry();}}
            byte[] result=out.toByteArray();cells(result);return result;
        }catch(BusinessException ex){throw ex;}catch(Exception ex){throw invalid("Không thể kết hợp mẫu và snapshot");}
    }
    private static BusinessException invalid(String m){return new BusinessException(m,HttpStatus.BAD_REQUEST);}
}
