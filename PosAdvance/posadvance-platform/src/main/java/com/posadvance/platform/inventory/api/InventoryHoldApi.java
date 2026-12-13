package com.posadvance.platform.inventory.api;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
/** Internal reservation lifecycle. No public transition REST or provider operation. */
public interface InventoryHoldApi {
    record Line(UUID sourceLineId,String productId,BigDecimal quantity,UUID configurationId) {
        public Line(UUID lineId,String product,BigDecimal qty){this(lineId,product,qty,null);}
    }
    record Hold(String merchantId,String storeId,String referenceType,UUID referenceId,long referenceVersion,String requestKey,List<Line> lines) {}
    record Transition(UUID reservationId,long expectedVersion,String requestKey,UUID orderId) {}
    record State(UUID id,String merchantId,String storeId,String referenceType,UUID referenceId,long referenceVersion,
                 String status,long version,UUID orderId,Instant createdAt,List<Line> lines) { public State { lines=List.copyOf(lines); } }
    record Availability(String productId,BigDecimal onHand,BigDecimal reserved,BigDecimal available) {}
    record Cost(UUID sourceLineId,String productId,UUID configurationId,BigDecimal quantity,BigDecimal unitCost,
                BigDecimal lineCogs,String costingMethod,String movementId,List<Lot> lots) { public Cost { lots=List.copyOf(lots); } }
    record Lot(String lotId,BigDecimal quantity,String pickingPolicy) {}
    record CommitResult(State state,List<Cost> costs) { public CommitResult { costs=List.copyOf(costs); } }
    record LotAvailability(String lotId,String productId,BigDecimal onHand,BigDecimal reserved,BigDecimal available,String status,java.time.LocalDateTime expiryAt) {}
    record Allocation(UUID sourceLineId,UUID configurationId,String productId,String lotId,BigDecimal quantity,String pickingPolicy) {}
    record Detail(State state,List<Allocation> lots) { public Detail { lots=List.copyOf(lots); } }
    Detail read(UUID reservationId);
    List<LotAvailability> lotAvailability(String merchantId,String storeId,String productId,int page,int size);
    State hold(Hold command);
    CommitResult commitOwned(Transition command);
    /** Caller must already establish authoritative paid/finality safety through the required integration fence. */
    State commit(Transition command);
    State release(Transition command);
    /** Một phần số lượng của một dòng reservation cần commit/release. */
    record PartialLine(UUID sourceLineId,BigDecimal quantity) {}
    record PartialTransition(UUID reservationId,long expectedVersion,String requestKey,UUID orderId,List<PartialLine> lines) {
        public PartialTransition { lines=lines==null?List.of():List.copyOf(lines); }
    }
    /** Commit từng phần exactly-once theo requestKey; phần còn lại vẫn HELD tới khi hết TTL/terminal. */
    State commitPartial(PartialTransition command);
    /** Release từng phần exactly-once theo requestKey; không giải phóng quá phần còn lại. */
    State releasePartial(PartialTransition command);
    List<Availability> availability(String merchantId,String storeId,List<String> productIds);
}
