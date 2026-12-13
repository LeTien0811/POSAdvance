package com.posadvance.platform.order.internal.domain;
import com.posadvance.platform.common.exception.BusinessException;
import java.math.BigDecimal; import java.util.List;
import org.springframework.http.HttpStatus;
/** Chọn promotion nonstack (DEC-08): chính sách tường minh, hòa priority+giá thì FAIL
 *  thay vì chọn tùy tiện; claim nguyên tử do PromotionClaimService phía price thực hiện. */
public final class PromotionTieSelection {
    private PromotionTieSelection() {}
    public record Candidate(String promotionId, int priority, BigDecimal resultingTotal) {}
    public static Candidate selectBestPrice(List<Candidate> candidates){
        if(candidates.isEmpty()) return null;
        var sorted=candidates.stream()
            .sorted(java.util.Comparator.comparing(Candidate::resultingTotal)
                .thenComparingInt(Candidate::priority)).toList();
        var best=sorted.get(0);
        if(sorted.size()>1){
            var second=sorted.get(1);
            if(second.resultingTotal().compareTo(best.resultingTotal())==0
               && second.priority()==best.priority())
                throw new BusinessException("PROMOTION_TIE_AMBIGUOUS",HttpStatus.CONFLICT);
        }
        return best;
    }
}
