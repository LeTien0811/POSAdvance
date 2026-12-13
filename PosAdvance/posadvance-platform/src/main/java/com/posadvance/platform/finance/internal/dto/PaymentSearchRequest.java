package com.posadvance.platform.finance.internal.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import java.sql.Timestamp;
import java.time.*;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** Existing startDate/endDate are aliases; ISO dates/times and legacy SQL timestamps are accepted. */
@Data
public class PaymentSearchRequest {
    private String storeId, status, paymentMethod, fromDate, toDate, startDate, endDate;
    private String orderId, paymentId, payosOrderCode;
    @Size(max=200) private String search;
    @Min(0) private int page=0;
    @Min(1) @Max(100) private int size=10;
    private String sort="createdAt,desc";
    private static final Set<String> SORT_FIELDS=Set.of("id","createdAt","amount","storeId","orderId","status","paymentMethod","payosOrderCode");

    public Pageable pageable() {
        if(page<0 || size<1 || size>100) throw new IllegalArgumentException("page>=0 and size=1..100 required");
        String[] parts=(text(sort)==null?"createdAt,desc":sort.trim()).split(",",-1);
        if(parts.length>2 || !SORT_FIELDS.contains(parts[0])) throw new IllegalArgumentException("Unsupported payment sort");
        Sort.Direction direction=parts.length==1?Sort.Direction.DESC:Sort.Direction.fromString(parts[1]);
        Sort order=Sort.by(direction,parts[0]);
        if(!"id".equals(parts[0])) order=order.and(Sort.by(direction,"id"));
        return PageRequest.of(page,size,order);
    }
    public Range range() {
        Bound from=bound(alias(fromDate,startDate),false), to=bound(alias(toDate,endDate),true);
        if(from!=null && to!=null && (from.value.after(to.value) || (to.exclusive && from.value.equals(to.value))))
            throw new IllegalArgumentException("fromDate must not exceed toDate");
        return new Range(from==null?null:from.value,to==null?null:to.value,to!=null && to.exclusive);
    }
    public UUID paymentUuid() { return text(paymentId)==null?null:UUID.fromString(paymentId.trim()); }
    public Long providerCode() { return text(payosOrderCode)==null?null:Long.valueOf(payosOrderCode.trim()); }
    public static String text(String value) { return value==null || value.isBlank()?null:value.trim(); }
    public static String filter(String value) { String s=text(value); return s==null || s.equalsIgnoreCase("ALL")?null:s.toUpperCase(Locale.ROOT); }
    private static String alias(String preferred,String legacy) {
        String a=text(preferred), b=text(legacy);
        if(a!=null && b!=null && !a.equals(b)) throw new IllegalArgumentException("Conflicting date aliases");
        return a==null?b:a;
    }
    private static Bound bound(String value,boolean upper) {
        if(value==null) return null;
        try {
            if(value.matches("\\d{4}-\\d{2}-\\d{2}")) {
                LocalDate day=LocalDate.parse(value);
                return new Bound(Timestamp.valueOf((upper?day.plusDays(1):day).atStartOfDay()),upper);
            }
            try { return new Bound(Timestamp.from(OffsetDateTime.parse(value).toInstant()),false); }
            catch(DateTimeParseException ignored) { return new Bound(Timestamp.valueOf(LocalDateTime.parse(value.replace(' ','T'))),false); }
        } catch(DateTimeException ex) { throw new IllegalArgumentException("Invalid payment date",ex); }
    }
    private record Bound(Timestamp value,boolean exclusive) {}
    public record Range(Timestamp from,Timestamp to,boolean toExclusive) {}
}
