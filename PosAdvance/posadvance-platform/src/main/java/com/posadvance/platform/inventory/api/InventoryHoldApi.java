package com.posadvance.platform.inventory.api;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
/**
 * Internal reservation lifecycle. No public transition REST or provider operation.
 *
 * <p>Đợt 6 (6A-2): {@code Line.quantity} luôn là số lượng đơn vị cơ sở đã
 * giữ. Snapshot đơn vị bán/giao dịch ({@code unitCode},
 * {@code transactionQuantity}, {@code conversionRate}, {@code baseUnitCode})
 * theo mẫu all-or-none của V5_149: caller Freeze (6A-4) truyền đủ bốn trường
 * và Backend đối chiếu hệ số với Product; caller cũ để trống cả bốn trường
 * vẫn chạy như trước. {@code Hold.expiresAt} là hạn giữ tường minh (Freeze
 * 15 phút); để trống thì dùng TTL thanh toán cấu hình
 * {@code inventory.reservation.payment-ttl-minutes}.</p>
 */
public interface InventoryHoldApi {
    record Line(UUID sourceLineId,String productId,BigDecimal quantity,UUID configurationId,
                String unitCode,BigDecimal transactionQuantity,BigDecimal conversionRate,String baseUnitCode) {
        public Line(UUID lineId,String product,BigDecimal qty,UUID configuration){
            this(lineId,product,qty,configuration,null,null,null,null);
        }
        public Line(UUID lineId,String product,BigDecimal qty){this(lineId,product,qty,null);}
    }
    record Hold(String merchantId,String storeId,String referenceType,UUID referenceId,long referenceVersion,
                String requestKey,List<Line> lines,Instant expiresAt,UUID reservationId) {
        public Hold(String merchant,String store,String type,UUID reference,long version,String key,List<Line> lines){
            this(merchant,store,type,reference,version,key,lines,null,null);
        }
        public Hold(String merchant,String store,String type,UUID reference,long version,String key,List<Line> lines,Instant expiresAt){
            this(merchant,store,type,reference,version,key,lines,expiresAt,null);
        }
    }
    record Transition(UUID reservationId,long expectedVersion,String requestKey,UUID orderId) {}
    record State(UUID id,String merchantId,String storeId,String referenceType,UUID referenceId,long referenceVersion,
                 String status,long version,UUID orderId,Instant createdAt,Instant expiresAt,List<Line> lines) {
        public State { lines=List.copyOf(lines); }
        public State(UUID id,String merchant,String store,String type,UUID reference,long referenceVersion,
                     String status,long version,UUID order,Instant created,List<Line> lines){
            this(id,merchant,store,type,reference,referenceVersion,status,version,order,created,null,lines);
        }
    }
    /** Tồn theo đơn vị cơ sở: khả dụng = onHand - reserved còn hạn. */
    record Availability(String productId,BigDecimal onHand,BigDecimal reserved,BigDecimal available) {}
    /** Khóa tra tồn theo đơn vị bán/giao dịch. */
    record UnitKey(String productId,String unitCode) {}
    /**
     * Tồn theo đơn vị bán: các trường {@code *Base} là đơn vị cơ sở,
     * {@code sellableQuantity} là số bán được theo {@code unitCode} (làm tròn
     * xuống scale 4 để không bán vượt). Sản phẩm không theo dõi tồn
     * (SERVICE/trackInventory=false) trả các trường số lượng {@code null}
     * nghĩa là không giới hạn bởi tồn, không bịa số 0.
     */
    record UnitAvailability(String productId,String unitCode,String baseUnitCode,BigDecimal conversionRate,
                            BigDecimal onHandBase,BigDecimal reservedBase,BigDecimal availableBase,
                            BigDecimal sellableQuantity) {}
    record Cost(UUID sourceLineId,String productId,UUID configurationId,BigDecimal quantity,BigDecimal unitCost,
                BigDecimal lineCogs,String costingMethod,String movementId,List<Lot> lots) { public Cost { lots=List.copyOf(lots); } }
    record Lot(String lotId,BigDecimal quantity,String pickingPolicy) {}
    record CommitResult(State state,List<Cost> costs) { public CommitResult { costs=List.copyOf(costs); } }
    /**
     * Tồn theo lô: {@code reserved} chỉ gồm reservation còn hạn (hold quá
     * {@code expiresAt} không trừ khả dụng dù job dọn chưa chạy);
     * {@code available} bằng 0 với lô không ACTIVE hoặc đã quá hạn sử dụng
     * (chặn cứng bán hàng hết hạn).
     */
    record LotAvailability(String lotId,String productId,BigDecimal onHand,BigDecimal reserved,BigDecimal available,String status,java.time.LocalDateTime expiryAt) {}
    record Allocation(UUID sourceLineId,UUID configurationId,String productId,String lotId,BigDecimal quantity,String pickingPolicy) {}
    record Detail(State state,List<Allocation> lots) { public Detail { lots=List.copyOf(lots); } }
    Detail read(UUID reservationId);
    List<LotAvailability> lotAvailability(String merchantId,String storeId,String productId,int page,int size);
    State hold(Hold command);
    /** Job he thong: expire hold HELD qua han dung mot lan, khong can actor. */
    default boolean expireDue(UUID reservationId,Instant now){return false;}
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
    /**
     * Availability batch theo đơn vị cơ sở. Đường đọc tồn thuần: một lượt
     * query balance + một lượt query reserved cho cả danh sách, không khóa
     * ghi balance/lot, không UPDATE; reservation quá {@code expiresAt}
     * không còn trừ khả dụng.
     */
    List<Availability> availability(String merchantId,String storeId,List<String> productIds);
    /** Availability batch theo đơn vị bán, hệ số quy đổi lấy từ Product. */
    List<UnitAvailability> availabilityByUnit(String merchantId,String storeId,List<UnitKey> keys);
}
