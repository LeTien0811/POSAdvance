package com.posadvance.platform.accounting.internal.tax.dto;
import com.posadvance.platform.accounting.api.tax.TaxTimelineResponse;
import java.util.List;
/** Transport dates are ISO strings; canonical TaxTimelineEntry remains unchanged. */
public record TaxTimelineHttpResponse(String merchantId,long revision,String recordedAsOf,List<Interval> entries) {
    public record Interval(String profileVersionId,String effectiveFrom,String effectiveTo,String decisionEventId) {}
    public static TaxTimelineHttpResponse from(TaxTimelineResponse v) {
        return new TaxTimelineHttpResponse(v.merchantId(),v.revision(),v.recordedAsOf()==null?null:v.recordedAsOf().toString(),v.entries().stream().map(e->new Interval(e.profileVersionId(),e.effectiveFrom().toString(),e.effectiveTo()==null?null:e.effectiveTo().toString(),e.decisionEventId())).toList());
    }
}
