package com.posadvance.platform.inventory.internal.reservation;
import com.posadvance.platform.inventory.api.*;
import com.posadvance.platform.inventory.api.InventoryHoldApi.*;
import com.posadvance.platform.inventory.api.ReservationIntegrationFence.Operation;
import com.posadvance.platform.inventory.internal.inventory.repository.*;
import com.posadvance.platform.inventory.internal.inventory.entity.InventoryBalance;
import com.posadvance.platform.common.context.*;
import com.posadvance.platform.common.spi.*;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.product.api.enums.InventoryTrackingMode;
import jakarta.persistence.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import java.time.Instant;
import java.math.*;
import java.util.*;
import java.util.function.Supplier;
@Service @RequiredArgsConstructor @Transactional(rollbackFor=Exception.class)
class InventoryHoldService implements InventoryHoldApi {
    private final InventoryHoldHeaderRepository holds;
    private final InventoryHoldLineRepository lines;
    private final ReservedQuantityQuery reservedQuery;
    private final com.posadvance.platform.product.api.ProductUomQueryApi productUom;
    private final InventoryHoldTransitionRepository transitions;
    private final InventoryBalanceRepository balances;
    private final InventoryMovementRepository movements;
    private final org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.product.api.ProductApi> productsProvider;
    private final org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.product.api.ProductConfigurationApi> configurationsProvider;

    /**
     * Lấy bean ProductApi thật do module sở hữu cung cấp.
     *
     * <p>BLOCKED_DECISION: contract này chưa có implementation đã chốt nguồn
     * dữ liệu/tenant scope, nên consumer chỉ giữ ObjectProvider để Spring
     * context khởi động được. Thiếu bean (hoặc có nhiều bean) thì dừng ngay
     * tại điểm dùng với lỗi 503 PRODUCT_PROVIDER_UNAVAILABLE: không trả dữ liệu giả, không bỏ qua
     * kiểm tra tenant/permission và không để NullPointerException che lỗi.
     * Khi module sở hữu có implementation thật, helper này tự nhận bean đó.</p>
     */
    private com.posadvance.platform.product.api.ProductApi products() {
        com.posadvance.platform.product.api.ProductApi provider = productsProvider == null ? null : productsProvider.getIfUnique();
        if (provider == null) {
            throw new BusinessException("PRODUCT_PROVIDER_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
        }
        return provider;
    }

    /**
     * Lấy bean ProductConfigurationApi thật do module sở hữu cung cấp.
     *
     * <p>BLOCKED_DECISION: contract này chưa có implementation đã chốt nguồn
     * dữ liệu/tenant scope, nên consumer chỉ giữ ObjectProvider để Spring
     * context khởi động được. Thiếu bean (hoặc có nhiều bean) thì dừng ngay
     * tại điểm dùng với lỗi 503 PRODUCT_CONFIGURATION_PROVIDER_UNAVAILABLE: không trả dữ liệu giả, không bỏ qua
     * kiểm tra tenant/permission và không để NullPointerException che lỗi.
     * Khi module sở hữu có implementation thật, helper này tự nhận bean đó.</p>
     */
    private com.posadvance.platform.product.api.ProductConfigurationApi configurations() {
        com.posadvance.platform.product.api.ProductConfigurationApi provider = configurationsProvider == null ? null : configurationsProvider.getIfUnique();
        if (provider == null) {
            throw new BusinessException("PRODUCT_CONFIGURATION_PROVIDER_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
        }
        return provider;
    }

    private final CurrentActorContextProvider actors;
    private final MembershipAuthorityApi authority;
    private final ScopedPermissionApi permissions;
    private final AuthorizationFenceApi sources;
    private final ObjectProvider<ReservationIntegrationFence> integrations;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.posadvance.platform.finance.api.shift.OperationalShiftGate operationalShifts;
    private final EntityManager em;
    private final com.fasterxml.jackson.databind.ObjectMapper mapper;
    @Value("${inventory.reservation.checkout-admission-enabled:false}") private boolean enabled;
    @Value("${inventory.reservation.payment-ttl-minutes:30}") private long paymentTtlMinutes;
    @Value("${inventory.valuation.method:MOVING_WEIGHTED_AVERAGE}") private String valuationMethod;

    public CommitResult commitOwned(Transition command){
        var state=transition(command,true);return new CommitResult(state,costEvidence(state));
    }
    public State hold(Hold command){
        // ORDER hold van theo co cutover; CART freeze (6A-4a) la duong
        // giu ton chinh thuc cua POS nen khong phu thuoc co do.
        if(!enabled && (command==null || !"CART".equals(command.referenceType())))throw error("RESERVATION_ADMISSION_DISABLED",HttpStatus.SERVICE_UNAVAILABLE);
        if(command==null || command.referenceId()==null || command.referenceVersion()<1 || (command.referenceType()==null || (!"ORDER".equals(command.referenceType()) && !"CART".equals(command.referenceType()))) || badKey(command.requestKey()))throw error("RESERVATION_INVALID_COMMAND",HttpStatus.BAD_REQUEST);
        var requested=normalize(command.lines());String hash=hash(command,requested);
        var createdAt=Instant.now();
        var expiresAt=command.expiresAt()!=null?command.expiresAt():createdAt.plus(java.time.Duration.ofMinutes(paymentTtlMinutes));
        if(!expiresAt.isAfter(createdAt))throw error("RESERVATION_INVALID_EXPIRY",HttpStatus.BAD_REQUEST);
        return orderOrScoped(command.referenceType().equals("ORDER")?command.referenceId():null,command.merchantId(),command.storeId(),()->{
            gate(command.merchantId(),command.storeId(),command.referenceType(),command.referenceId(),command.referenceVersion(),requested,Operation.HOLD,null);
            var prior=holds.findByMerchantIdAndStoreIdAndRequestKey(command.merchantId(),command.storeId(),command.requestKey());
            if(prior.isPresent()){if(!hash.equals(prior.get().getPayloadHash()))throw error("RESERVATION_IDEMPOTENCY_CONFLICT",HttpStatus.CONFLICT);return view(prior.get());}
            tracking(command.merchantId(),command.storeId(),requested);validateUnitSnapshots(command.merchantId(),requested);
            var locked=balanceLocks(command.merchantId(),command.storeId(),requested.stream().map(Line::productId).toList());
            Map<String,BigDecimal> totals=new TreeMap<>();for(var line:requested)totals.merge(line.productId(),line.quantity(),BigDecimal::add);
            var reservedByProduct=reservedQuery.activeReserved(command.merchantId(),List.of(command.storeId()),totals.keySet())
                    .getOrDefault(command.storeId(),Map.of());
            for(var entry:totals.entrySet()){var b=locked.get(entry.getKey());var available=b.getOnHandQty().subtract(reservedByProduct.getOrDefault(entry.getKey(),BigDecimal.ZERO));if(available.compareTo(entry.getValue())<0)throw error("RESERVATION_INSUFFICIENT_AVAILABLE",HttpStatus.CONFLICT);}
            var h=new InventoryHoldHeader();h.setId(command.reservationId()!=null?command.reservationId():("ORDER".equals(command.referenceType())?command.referenceId():UUID.randomUUID()));h.setMerchantId(command.merchantId());h.setStoreId(command.storeId());h.setReferenceType(command.referenceType());h.setReferenceId(command.referenceId());h.setReferenceVersion(command.referenceVersion());h.setRequestKey(command.requestKey());h.setPayloadHash(hash);h.setStatus("HELD");h.setVersion(1);h.setCreatedBy(actors.current().keycloakUserId());h.setCreatedAt(createdAt);h.setUpdatedAt(createdAt);h.setExpiresAt(expiresAt);holds.saveAndFlush(h);
            for(var line:requested){var l=new InventoryHoldLine();l.setId(UUID.randomUUID());l.setReservationId(h.getId());l.setSourceLineId(line.sourceLineId());l.setProductId(line.productId());l.setQuantity(line.quantity());l.setConfigurationId(line.configurationId());
                l.setUnitCode(line.unitCode());l.setTransactionQuantity(line.transactionQuantity());l.setConversionRate(line.conversionRate());l.setBaseUnitCode(line.baseUnitCode());
                l.setBaseQuantity(line.unitCode()==null?null:line.quantity());lines.save(l);}lines.flush();allocateLots(h,requested,locked);return view(h);
        });
    }
    public State commit(Transition command){return transition(command,true);}
    public State release(Transition command){return transition(command,false);}
    private State transition(Transition command,boolean commit){
        if(command==null || command.reservationId()==null || command.expectedVersion()<1 || badKey(command.requestKey()) || (commit && command.orderId()==null))throw error("RESERVATION_INVALID_TRANSITION",HttpStatus.BAD_REQUEST);
        var observed=holds.findById(command.reservationId()).orElseThrow(InventoryHoldService::denied);
        return orderOrScoped(command.orderId(),observed.getMerchantId(),observed.getStoreId(),()->{
            String wanted=commit?"COMMITTED":"RELEASED";
            boolean replay=wanted.equals(observed.getStatus()) && command.requestKey().equals(observed.getTerminalKey()) && Objects.equals(command.orderId(),observed.getOrderId());
            var observedLines=view(observed).lines();gate(observed.getMerchantId(),observed.getStoreId(),observed.getReferenceType(),observed.getReferenceId(),observed.getReferenceVersion(),observedLines,replay?Operation.REPLAY:(commit?Operation.COMMIT:Operation.RELEASE),command.orderId());
            if(commit && !replay)tracking(observed.getMerchantId(),observed.getStoreId(),observedLines);
            var h=holds.lock(observed.getId()).orElseThrow(InventoryHoldService::denied);em.refresh(h,LockModeType.PESSIMISTIC_WRITE);
            if("ORDER".equals(h.getReferenceType()) && command.orderId()!=null && !h.getReferenceId().equals(command.orderId()))throw error("RESERVATION_ORDER_SCOPE_MISMATCH",HttpStatus.CONFLICT);
            if(wanted.equals(h.getStatus()) && command.requestKey().equals(h.getTerminalKey()) && Objects.equals(command.orderId(),h.getOrderId()))return view(h);
            if(replay)throw error("RESERVATION_STATE_CHANGED",HttpStatus.CONFLICT);
            if(!"HELD".equals(h.getStatus()) || h.getVersion()!=command.expectedVersion())throw error("RESERVATION_STATE_CHANGED",HttpStatus.CONFLICT);
            var existingTransitions=transitions.findByReservationIdOrderByCreatedAt(h.getId());
            if(expired(h,Instant.now())){
                // Giải phóng đúng phần lô còn lại chưa commit/release khi hết TTL.
                releaseLotsRemaining(h,existingTransitions);h.setStatus("EXPIRED");h.setTerminalKey(command.requestKey());h.setVersion(Math.addExact(h.getVersion(),1));h.setUpdatedAt(Instant.now());holds.saveAndFlush(h);
                return view(h);
            }
            if(!existingTransitions.isEmpty())throw error("RESERVATION_PARTIAL_TRANSITIONS_EXIST",HttpStatus.CONFLICT);
            var requested=view(h).lines();
            boolean cartRelease=!commit && "CART".equals(h.getReferenceType()) && command.orderId()==null;
            // 6A-4b: commit hold CART frozen vao don frozenOrderId; fence
            // nguon da chung minh gio FROZEN + allocation du tong don.
            boolean cartCommit=commit && "CART".equals(h.getReferenceType()) && command.orderId()!=null;
            if(!cartRelease && !cartCommit && (!"ORDER".equals(h.getReferenceType()) || !h.getReferenceId().equals(command.orderId())))
                throw error("RESERVATION_LEGACY_BOOKKEEPING_RECONCILIATION_REQUIRED",HttpStatus.CONFLICT);
            var locked=balanceLocks(h.getMerchantId(),h.getStoreId(),requested.stream().map(Line::productId).toList());
            if(commit)consumeOwned(h,requested,locked,command.orderId());
            else releaseLots(h);
            h.setCompletedBy(commit?"SYSTEM:ORDER_FULFILLMENT":actors.current().keycloakUserId());h.setStatus(wanted);h.setTerminalKey(command.requestKey());h.setOrderId(command.orderId());h.setVersion(Math.addExact(h.getVersion(),1));h.setUpdatedAt(Instant.now());holds.saveAndFlush(h);return view(h);
        });
    }
    public State commitPartial(PartialTransition command){return partialTransition(command,true);}
    public State releasePartial(PartialTransition command){return partialTransition(command,false);}
    private State partialTransition(PartialTransition command,boolean commit){
        if(command==null || command.reservationId()==null || command.expectedVersion()<1 || badKey(command.requestKey())
                || command.lines().isEmpty() || command.lines().size()>100
                || (commit && command.orderId()==null))throw error("RESERVATION_INVALID_PARTIAL_TRANSITION",HttpStatus.BAD_REQUEST);
        var observed=holds.findById(command.reservationId()).orElseThrow(InventoryHoldService::denied);
        return orderOrScoped(command.orderId(),observed.getMerchantId(),observed.getStoreId(),()->{
            var heldLines=view(observed).lines();
            gate(observed.getMerchantId(),observed.getStoreId(),observed.getReferenceType(),observed.getReferenceId(),
                    observed.getReferenceVersion(),heldLines,commit?Operation.COMMIT:Operation.RELEASE,command.orderId());
            var h=holds.lock(observed.getId()).orElseThrow(InventoryHoldService::denied);
            em.refresh(h,LockModeType.PESSIMISTIC_WRITE);
            String type=commit?"COMMIT":"RELEASE";
            String payload=partialHash(type,command);
            var prior=transitions.findByReservationIdOrderByCreatedAt(h.getId()).stream()
                    .filter(t->command.requestKey().equals(t.getRequestKey())).toList();
            if(!prior.isEmpty()){
                if(prior.stream().anyMatch(t->!payload.equals(t.getPayloadHash())))
                    throw error("RESERVATION_IDEMPOTENCY_CONFLICT",HttpStatus.CONFLICT);
                return view(h);
            }
            if(!"HELD".equals(h.getStatus()) || h.getVersion()!=command.expectedVersion())
                throw error("RESERVATION_STATE_CHANGED",HttpStatus.CONFLICT);
            var allTransitions=transitions.findByReservationIdOrderByCreatedAt(h.getId());
            if(expired(h,Instant.now())){
                releaseLotsRemaining(h,allTransitions);h.setStatus("EXPIRED");h.setTerminalKey(command.requestKey());
                h.setVersion(Math.addExact(h.getVersion(),1));h.setUpdatedAt(Instant.now());holds.saveAndFlush(h);
                return view(h);
            }
            Map<UUID,Line> heldByLine=new HashMap<>();
            for(var line:heldLines)heldByLine.put(line.sourceLineId(),line);
            Map<UUID,BigDecimal> requested=new TreeMap<>();
            for(var line:command.lines()){
                if(line==null || line.sourceLineId()==null || !heldByLine.containsKey(line.sourceLineId())
                        || line.quantity()==null || line.quantity().signum()<=0)
                    throw error("RESERVATION_INVALID_PARTIAL_TRANSITION",HttpStatus.BAD_REQUEST);
                requested.merge(line.sourceLineId(),line.quantity(),BigDecimal::add);
            }
            for(var entry:requested.entrySet()){
                var held=heldByLine.get(entry.getKey());
                BigDecimal committed=allTransitions.stream()
                        .filter(t->entry.getKey().equals(t.getSourceLineId()) && "COMMIT".equals(t.getTransitionType()))
                        .map(InventoryHoldTransition::getQuantity).reduce(BigDecimal.ZERO,BigDecimal::add);
                BigDecimal released=allTransitions.stream()
                        .filter(t->entry.getKey().equals(t.getSourceLineId()) && "RELEASE".equals(t.getTransitionType()))
                        .map(InventoryHoldTransition::getQuantity).reduce(BigDecimal.ZERO,BigDecimal::add);
                var ledger=new com.posadvance.platform.inventory.internal.domain.InventoryAvailability.PartialTransition(
                        held.quantity(),committed,released);
                if(commit)ledger.commit(entry.getValue());else ledger.release(entry.getValue());
            }
            var locked=balanceLocks(h.getMerchantId(),h.getStoreId(),
                    requested.keySet().stream().map(id->heldByLine.get(id).productId()).toList());
            var allocations=allocations(h.getId());
            var lots=new TreeMap<String,com.posadvance.platform.inventory.internal.stock.entity.StockLot>();
            if(commit){
                for(var id:new TreeSet<>(allocations.stream().map(InventoryHoldLot::getLotId).toList())){
                    var lot=em.find(com.posadvance.platform.inventory.internal.stock.entity.StockLot.class,id,LockModeType.PESSIMISTIC_READ);
                    if(lot==null)throw error("RESERVATION_LOT_MISSING",HttpStatus.CONFLICT);
                    em.refresh(lot,LockModeType.PESSIMISTIC_READ);
                    lots.put(id,lot);
                }
            }
            var lotBalances=lockLots(allocations.stream().map(InventoryHoldLot::getLotId).toList(),h);
            var now=java.time.LocalDateTime.now();
            var method=com.posadvance.platform.inventory.internal.domain.InventoryValuation.Method.parse(valuationMethod);
            for(var entry:requested.entrySet()){
                var held=heldByLine.get(entry.getKey());
                var lineAllocations=allocations.stream().filter(a->entry.getKey().equals(a.getSourceLineId())).toList();
                // Trừ dần tổng lượng đã transition trước đó theo đúng thứ tự allocation để không chiếm giữ chỗ của reservation khác cùng lô.
                BigDecimal skipAlready=allTransitions.stream()
                        .filter(t->entry.getKey().equals(t.getSourceLineId()))
                        .map(InventoryHoldTransition::getQuantity).reduce(BigDecimal.ZERO,BigDecimal::add);
                var remaining=entry.getValue();
                List<com.posadvance.platform.inventory.internal.domain.InventoryValuation.CostLayer> consumedLayers=new ArrayList<>();
                for(var allocation:lineAllocations){
                    BigDecimal skipped=skipAlready.min(allocation.getQuantity());
                    skipAlready=skipAlready.subtract(skipped);
                    BigDecimal allocationRemaining=allocation.getQuantity().subtract(skipped);
                    if(allocationRemaining.signum()==0)continue;
                    if(remaining.signum()==0)break;
                    var lotBalance=lotBalances.get(allocation.getLotId());
                    if(lotBalance==null || lotBalance.getReservedQty().signum()<0)
                        throw error("RESERVATION_LOT_EVIDENCE_DRIFT",HttpStatus.CONFLICT);
                    BigDecimal take=remaining.min(allocationRemaining).min(lotBalance.getReservedQty());
                    if(take.signum()==0)continue;
                    lotBalance.setReservedQty(lotBalance.getReservedQty().subtract(take));
                    if(commit){
                        lotBalance.setOnHandQty(lotBalance.getOnHandQty().subtract(take));
                        var lot=lots.get(allocation.getLotId());
                        consumedLayers.add(new com.posadvance.platform.inventory.internal.domain.InventoryValuation.CostLayer(
                                allocation.getLotId(),take,lot.getUnitCost(),
                                lot.getReceivedAt()==null?null:lot.getReceivedAt().atZone(java.time.ZoneId.systemDefault()).toInstant()));
                    }
                    remaining=remaining.subtract(take);
                }
                if(!lineAllocations.isEmpty() && remaining.signum()!=0)
                    throw error("RESERVATION_LOT_EVIDENCE_DRIFT",HttpStatus.CONFLICT);
                if(commit){
                    var balance=locked.get(held.productId());
                    if(balance.getOnHandQty().compareTo(entry.getValue())<0)
                        throw error("RESERVATION_CAPACITY_DRIFT",HttpStatus.CONFLICT);
                    var issue=computeDec09IssueCost(method,balance,consumedLayers,entry.getValue());
                    var movement=new com.posadvance.platform.inventory.internal.inventory.entity.InventoryMovement();
                    movement.setMerchantId(h.getMerchantId());movement.setStoreId(h.getStoreId());
                    movement.setMerchantProductId(held.productId());
                    movement.setMovementType(com.posadvance.platform.inventory.internal.inventory.enums.MovementType.SALE);
                    movement.setQuantityDelta(entry.getValue().negate());movement.setUnitCost(issue.unitCost());
                    movement.setLineCogs(issue.lineCogs());
                    movement.setCostingMethod(method.name()+(issue.provisional()?"_PROVISIONAL":""));
                    movement.setConfigurationId(held.configurationId());movement.setReservationId(h.getId());
                    movement.setSourceType("POS_SALE");movement.setSourceId(command.orderId().toString());
                    movement.setSourceLineId(entry.getKey().toString());
                    movement.setIdempotencyKey("RSV_PARTIAL_"+command.requestKey()+"_"+entry.getKey());
                    movement.setOccurredAt(now);movements.save(movement);
                    balance.setOnHandQty(balance.getOnHandQty().subtract(entry.getValue()));
                }
                var transition=new InventoryHoldTransition();
                transition.setId(UUID.randomUUID());transition.setReservationId(h.getId());
                transition.setSourceLineId(entry.getKey());transition.setTransitionType(type);
                transition.setQuantity(entry.getValue());transition.setRequestKey(command.requestKey());
                transition.setPayloadHash(payload);transition.setCreatedAt(Instant.now());
                transitions.save(transition);
            }
            transitions.flush();
            var after=transitions.findByReservationIdOrderByCreatedAt(h.getId());
            boolean terminal=heldLines.stream().allMatch(line->{
                BigDecimal done=after.stream().filter(t->line.sourceLineId().equals(t.getSourceLineId()))
                        .map(InventoryHoldTransition::getQuantity).reduce(BigDecimal.ZERO,BigDecimal::add);
                return done.compareTo(line.quantity())==0;
            });
            if(terminal){
                boolean allCommit=after.stream().allMatch(t->"COMMIT".equals(t.getTransitionType()));
                boolean allRelease=after.stream().allMatch(t->"RELEASE".equals(t.getTransitionType()));
                h.setStatus(allCommit?"COMMITTED":allRelease?"RELEASED":"PARTIALLY_SETTLED");
                h.setTerminalKey(command.requestKey());h.setOrderId(command.orderId());
            }
            h.setVersion(Math.addExact(h.getVersion(),1));h.setUpdatedAt(Instant.now());
            holds.saveAndFlush(h);return view(h);
        });
    }
    private String partialHash(String type,PartialTransition command){
        try{var text=mapper.writeValueAsString(List.of(type,command.reservationId().toString(),
                String.valueOf(command.orderId()),command.lines()));
            return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(java.nio.charset.StandardCharsets.UTF_8)));}
        catch(Exception ex){throw new IllegalArgumentException("RESERVATION_PAYLOAD_INVALID");}
    }
    public Detail read(UUID id){
        if(id==null)throw denied();var h=holds.findById(id).orElseThrow(InventoryHoldService::denied);
        return readScoped(h.getMerchantId(),h.getStoreId(),()->new Detail(view(h),allocations(id).stream().map(a->new Allocation(a.getSourceLineId(),a.getConfigurationId(),a.getProductId(),a.getLotId(),a.getQuantity(),a.getPickingPolicy())).toList()));
    }
    public List<LotAvailability> lotAvailability(String merchant,String store,String product,int page,int size){
        if(blank(product) || page<0 || page>10000 || size<1 || size>100)throw error("RESERVATION_INVALID_PAGE",HttpStatus.BAD_REQUEST);
        return readScoped(merchant,store,()->{
            // Mot query join lot + balance cho ca trang, khong query tung lo (6A-2 het N+1).
            var rows=em.createQuery("select l,b from StockLot l left join LotBalance b on b.lotId=l.lotId and b.merchantId=l.merchantId and b.storeId=l.storeId and b.merchantProductId=l.merchantProductId where l.merchantId=:m and l.storeId=:s and l.merchantProductId=:p order by l.lotId",Object[].class)
                .setParameter("m",merchant).setParameter("s",store).setParameter("p",product).setFirstResult(page*size).setMaxResults(size).getResultList();
            var now=Instant.now();var nowLocal=java.time.LocalDateTime.now();
            var expiredRemaining=expiredLotRemaining(merchant,store,
                    rows.stream().map(r->((com.posadvance.platform.inventory.internal.stock.entity.StockLot)r[0]).getLotId()).toList(),now);
            List<LotAvailability> result=new ArrayList<>();
            for(var row:rows){
                var l=(com.posadvance.platform.inventory.internal.stock.entity.StockLot)row[0];
                var b=(com.posadvance.platform.inventory.internal.stock.entity.LotBalance)row[1];
                if(b==null)throw denied();
                // Cot reserved_qty gom ca hold da qua expiresAt; tru phan het han con lai
                // de kha dung khong bi tru hai lan trong luc job don chua chay.
                var reserved=b.getReservedQty().subtract(expiredRemaining.getOrDefault(l.getLotId(),BigDecimal.ZERO));
                if(reserved.signum()<0)throw error("RESERVATION_LOT_CAPACITY_DRIFT",HttpStatus.CONFLICT);
                boolean sellable="ACTIVE".equals(l.getStatus()) && (l.getExpiryAt()==null || l.getExpiryAt().isAfter(nowLocal));
                var available=sellable?b.getOnHandQty().subtract(reserved):BigDecimal.ZERO;
                if(available.signum()<0)throw error("RESERVATION_LOT_CAPACITY_DRIFT",HttpStatus.CONFLICT);
                result.add(new LotAvailability(l.getLotId(),product,b.getOnHandQty(),reserved,available,l.getStatus(),l.getExpiryAt()));
            }
            return List.copyOf(result);
        });
    }
    private <T>T readScoped(String merchant,String store,Supplier<T> action){
        if(blank(merchant) || blank(store) || !(SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken jwt) || !jwt.isAuthenticated())throw denied();
        var a=actor(merchant,store,"INVENTORY_OVERVIEW");return sources.within(merchant,store,List.of(a),List.of(),List.of(),()->{
            var cur=actor(merchant,store,"INVENTORY_OVERVIEW");
            if(operationalShifts!=null && !operationalShifts.allows(cur,store,permissions.allowed(cur,com.posadvance.platform.finance.api.shift.OperationalShiftGate.EXEMPT)))
                throw new BusinessException("OPERATIONAL_SHIFT_REQUIRED",HttpStatus.FORBIDDEN);
            return action.get();
        });
    }
    public List<Availability> availability(String merchant,String store,List<String> ids){
        if(ids==null || ids.isEmpty() || ids.size()>100 || ids.stream().anyMatch(InventoryHoldService::blank))throw error("RESERVATION_INVALID_PRODUCTS",HttpStatus.BAD_REQUEST);
        return readScoped(merchant,store,()->{
            // Duong doc ton thuan (6A-2): mot query balance + mot query reserved
            // cho ca danh sach, khong balanceLocks/FOR UPDATE, khong UPDATE.
            // Transaction van la transaction ghi vi AuthorizationFence khoa
            // nguon quyen; ban than duong ton chi SELECT thuong.
            var wanted=new TreeSet<>(ids);
            Map<String,InventoryBalance> byProduct=new HashMap<>();
            for(var b:balances.findByMerchantIdAndStoreIdAndMerchantProductIdIn(merchant,store,wanted))
                byProduct.put(b.getMerchantProductId(),b);
            var reservedByProduct=reservedQuery.activeReserved(merchant,List.of(store),wanted)
                    .getOrDefault(store,Map.of());
            List<Availability> result=new ArrayList<>();
            for(var id:wanted){
                var b=byProduct.get(id);
                // Chua co dong ton tai Diem = ton 0 khi doc/hien thi
                // (6B-1A-FIX1), khong lam sap ca trang catalog. Duong
                // giu hang that (balanceLocks) van chan cung.
                var onHand=b==null?BigDecimal.ZERO:b.getOnHandQty();
                var reserved=reservedByProduct.getOrDefault(id,BigDecimal.ZERO);
                var available=onHand.subtract(reserved);
                if(available.signum()<0)throw error("RESERVATION_CAPACITY_DRIFT",HttpStatus.CONFLICT);
                result.add(new Availability(id,onHand,reserved,available));
            }
            return List.copyOf(result);
        });
    }
    public List<UnitAvailability> availabilityByUnit(String merchant,String store,List<UnitKey> keys){
        if(keys==null || keys.isEmpty() || keys.size()>100
                || keys.stream().anyMatch(k->k==null || blank(k.productId()) || blank(k.unitCode())))
            throw error("RESERVATION_INVALID_PRODUCTS",HttpStatus.BAD_REQUEST);
        return readScoped(merchant,store,()->{
            var wanted=new TreeSet<>(Comparator.comparing(UnitKey::productId).thenComparing(UnitKey::unitCode));
            wanted.addAll(keys);
            var uomKeys=wanted.stream()
                    .map(k->new com.posadvance.platform.product.api.ProductCatalogQueryApi.ProductUomKey(k.productId(),k.unitCode()))
                    .toList();
            var views=productUom.validateProductUomForTransaction(merchant,uomKeys);
            var summaries=productUom.findSummariesByIds(merchant,
                    wanted.stream().map(UnitKey::productId).collect(java.util.stream.Collectors.toSet()));
            var trackedIds=wanted.stream().map(UnitKey::productId)
                    .filter(id->{var summary=summaries.get(id);return summary!=null && summary.trackInventory();})
                    .collect(java.util.stream.Collectors.toSet());
            Map<String,InventoryBalance> byProduct=new HashMap<>();
            Map<String,BigDecimal> reservedByProduct=Map.of();
            if(!trackedIds.isEmpty()){
                for(var b:balances.findByMerchantIdAndStoreIdAndMerchantProductIdIn(merchant,store,trackedIds))
                    byProduct.put(b.getMerchantProductId(),b);
                reservedByProduct=reservedQuery.activeReserved(merchant,List.of(store),trackedIds)
                        .getOrDefault(store,Map.of());
            }
            List<UnitAvailability> result=new ArrayList<>();
            for(var key:wanted){
                var view=views.get(new com.posadvance.platform.product.api.ProductCatalogQueryApi.ProductUomKey(key.productId(),key.unitCode()));
                var summary=summaries.get(key.productId());
                if(view==null || summary==null)throw error("RESERVATION_UNIT_INVALID",HttpStatus.BAD_REQUEST);
                if(!summary.trackInventory()){
                    // SERVICE/khong theo doi ton: khong gioi han boi ton, khong bia so 0.
                    result.add(new UnitAvailability(key.productId(),key.unitCode(),view.baseUomCode(),
                            view.conversionFactor(),null,null,null,null));
                    continue;
                }
                var b=byProduct.get(key.productId());
                // Thieu dong ton = het hang (ton 0), khong 409 ca trang.
                var onHand=b==null?BigDecimal.ZERO:b.getOnHandQty();
                var reserved=reservedByProduct.getOrDefault(key.productId(),BigDecimal.ZERO);
                var available=onHand.subtract(reserved);
                if(available.signum()<0)throw error("RESERVATION_CAPACITY_DRIFT",HttpStatus.CONFLICT);
                result.add(new UnitAvailability(key.productId(),key.unitCode(),view.baseUomCode(),
                        view.conversionFactor(),onHand,reserved,available,
                        com.posadvance.platform.inventory.internal.domain.InventoryAvailability
                                .sellableQuantity(available,view.conversionFactor())));
            }
            return List.copyOf(result);
        });
    }
    /**
     * Phan reserved con lai tren tung lo thuoc cac hold HELD da qua expiresAt
     * (da tru commit/release tung phan theo dung thu tu allocation). Dung de
     * availability/phan bo lo khong bi hold het han chan trong luc job don
     * chua chay; job expire se tru cot reserved_qty that sau.
     */
    private Map<String,BigDecimal> expiredLotRemaining(String merchant,String store,Collection<String> lotIds,Instant now){
        if(lotIds==null || lotIds.isEmpty())return Map.of();
        var rows=em.createQuery("select a from InventoryHoldLot a, InventoryHoldHeader h where a.reservationId=h.id and h.merchantId=:m and h.storeId=:s and h.status='HELD' and h.expiresAt<=:now and a.lotId in :lots order by a.lotId,a.sourceLineId",InventoryHoldLot.class)
                .setParameter("m",merchant).setParameter("s",store).setParameter("now",now)
                .setParameter("lots",new TreeSet<>(lotIds)).getResultList();
        if(rows.isEmpty())return Map.of();
        Map<String,BigDecimal> settledByLine=new HashMap<>();
        var reservationIds=rows.stream().map(InventoryHoldLot::getReservationId).collect(java.util.stream.Collectors.toSet());
        for(var t:transitions.findByReservationIdIn(reservationIds))
            settledByLine.merge(t.getReservationId()+":"+t.getSourceLineId(),t.getQuantity(),BigDecimal::add);
        Map<String,BigDecimal> result=new HashMap<>();
        for(var a:rows){
            var lineKey=a.getReservationId()+":"+a.getSourceLineId();
            BigDecimal skip=settledByLine.getOrDefault(lineKey,BigDecimal.ZERO);
            BigDecimal skipped=skip.min(a.getQuantity());
            settledByLine.put(lineKey,skip.subtract(skipped));
            BigDecimal remaining=a.getQuantity().subtract(skipped);
            if(remaining.signum()>0)result.merge(a.getLotId(),remaining,BigDecimal::add);
        }
        return result;
    }
    private boolean expired(InventoryHoldHeader h,Instant now){
        // Du lieu truoc V5_150 duoc backfill expiresAt; fallback giu ngu nghia TTL cu neu con null.
        var expiresAt=h.getExpiresAt()!=null?h.getExpiresAt()
                :h.getCreatedAt().plus(java.time.Duration.ofMinutes(paymentTtlMinutes));
        return com.posadvance.platform.inventory.internal.domain.InventoryAvailability.isExpired(expiresAt,now);
    }
    /**
     * Job don het han (6A-2): chuyen mot hold HELD da qua expiresAt sang
     * EXPIRED va nha phan lo con lai dung mot lan. Idempotent theo trang
     * thai duoi khoa header: job chay chong/chay lai tra false, khong nha
     * hai lan. Khong qua gate/actor vi day la tac vu he thong, khong doi
     * quyet dinh thanh toan cua don.
     */
    public boolean expireDue(UUID reservationId,Instant now){
        var h=holds.lock(reservationId).orElse(null);
        if(h==null)return false;
        em.refresh(h,LockModeType.PESSIMISTIC_WRITE);
        if(!"HELD".equals(h.getStatus()) || !expired(h,now))return false;
        releaseLotsRemaining(h,transitions.findByReservationIdOrderByCreatedAt(h.getId()));
        h.setStatus("EXPIRED");h.setTerminalKey("EXPIRE_JOB:"+h.getId());
        h.setCompletedBy("SYSTEM:RESERVATION_EXPIRY");
        h.setVersion(Math.addExact(h.getVersion(),1));h.setUpdatedAt(now);
        holds.saveAndFlush(h);
        return true;
    }
    /** Doi chieu snapshot don vi tren dong hold voi he so that cua Product. */
    private void validateUnitSnapshots(String merchant,List<Line> requested){
        var withSnapshot=requested.stream().filter(l->l.unitCode()!=null).toList();
        if(withSnapshot.isEmpty())return;
        var keys=withSnapshot.stream()
                .map(l->new com.posadvance.platform.product.api.ProductCatalogQueryApi.ProductUomKey(l.productId(),l.unitCode()))
                .toList();
        var views=productUom.validateProductUomForTransaction(merchant,keys);
        for(var line:withSnapshot){
            var view=views.get(new com.posadvance.platform.product.api.ProductCatalogQueryApi.ProductUomKey(line.productId(),line.unitCode()));
            if(view==null || !view.baseUomCode().equals(line.baseUnitCode())
                    || view.conversionFactor().compareTo(line.conversionRate())!=0)
                throw error("RESERVATION_UNIT_SNAPSHOT_MISMATCH",HttpStatus.CONFLICT);
        }
    }
    private <T>T scoped(String merchant,String store,Supplier<T> action){
        if(blank(merchant) || blank(store) || !(SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken jwt) || !jwt.isAuthenticated())throw denied();
        var a=actor(merchant,store);return sources.within(merchant,store,List.of(a),List.of(),List.of(),()->{
            if(operationalShifts!=null)operationalShifts.fence(merchant,store);
            actor(merchant,store);
            return action.get();
        });
    }
    private <T>T orderOrScoped(UUID order,String merchant,String store,Supplier<T> action){
        var providers=integrations.orderedStream().limit(2).toList();
        if(order!=null && providers.size()==1 && providers.getFirst().hasOrderAuthority(order))return action.get();
        return scoped(merchant,store,action);
    }
    private CurrentActorContext actor(String merchant,String store){return actor(merchant,store,"POS_OPERATION");}
    private CurrentActorContext actor(String merchant,String store,String permission){var a=actors.current();if(a==null || !merchant.equals(a.merchantId()))throw denied();var actual=authority.resolve(new CurrentActorContext(a.membershipScope(),a.keycloakUserId(),a.membershipId(),a.merchantId(),a.membershipType(),a.membershipDomain(),store,a.bindingId(),a.bindingVersion(),a.membershipVersion())).actor();if(!permissions.allowed(actual,permission))throw denied();return actual;}
    private void gate(String merchant,String store,String type,UUID ref,long revision,List<Line> requested,Operation operation,UUID order){var providers=integrations.orderedStream().limit(2).toList();if(providers.size()!=1)throw error("RESERVATION_SOURCE_FINALITY_FENCE_REQUIRED",HttpStatus.SERVICE_UNAVAILABLE);providers.getFirst().requireReady(merchant,store,type,ref,revision,requested,operation,order);}
    private void tracking(String merchant,String store,List<Line> requested){
        for(var l:requested.stream().sorted(Comparator.comparing(Line::productId)).toList()){var c=configurations().requirePinned(merchant,store,l.productId(),l.configurationId());
            if(c.trackingMode()==InventoryTrackingMode.UNTRACKED)throw error("UNTRACKED_REQUIRES_NO_PHYSICAL_HOLD",HttpStatus.CONFLICT);
            if((c.trackingMode()==InventoryTrackingMode.BATCH || c.trackingMode()==InventoryTrackingMode.LOT_TRACKED) && c.pickingPolicy()==null)
                throw error("RESERVATION_EXPLICIT_PICKING_POLICY_REQUIRED",HttpStatus.CONFLICT);
        }
    }
    private Map<String,InventoryBalance> balanceLocks(String merchant,String store,List<String> ids){Map<String,InventoryBalance> result=new TreeMap<>();for(var id:new TreeSet<>(ids)){var b=balances.findForSaleUpdate(store,id).orElseThrow(()->error("RESERVATION_BALANCE_UNAVAILABLE",HttpStatus.CONFLICT));em.refresh(b,LockModeType.PESSIMISTIC_WRITE);if(!merchant.equals(b.getMerchantId()))throw denied();result.put(id,b);}return result;}
    private List<InventoryHoldLot> allocations(UUID id){return em.createQuery("select a from InventoryHoldLot a where a.reservationId=:id order by a.lotId,a.sourceLineId",InventoryHoldLot.class).setParameter("id",id).getResultList();}
    private void allocateLots(InventoryHoldHeader h,List<Line> requested,Map<String,InventoryBalance> locked){
        var candidate=new TreeMap<String,com.posadvance.platform.inventory.internal.stock.entity.StockLot>();
        Map<UUID,com.posadvance.platform.product.api.ProductConfigurationApi.Snapshot> configs=new HashMap<>();
        var lotTrackedProductIds=new TreeSet<String>();
        for(var line:requested){var c=configurations().historical(h.getMerchantId(),h.getStoreId(),line.productId(),line.configurationId());configs.put(line.sourceLineId(),c);
            if(c.trackingMode()==InventoryTrackingMode.BATCH || c.trackingMode()==InventoryTrackingMode.LOT_TRACKED)
                lotTrackedProductIds.add(line.productId());
        }
        if(!lotTrackedProductIds.isEmpty()){
            // Mot query candidate lot cho ca hold, khong query theo tung dong.
            for(var lot:em.createQuery("select l from StockLot l where l.merchantId=:m and l.storeId=:s and l.merchantProductId in :products order by l.lotId",com.posadvance.platform.inventory.internal.stock.entity.StockLot.class)
                .setParameter("m",h.getMerchantId()).setParameter("s",h.getStoreId()).setParameter("products",lotTrackedProductIds).getResultList())
                candidate.put(lot.getLotId(),lot);
        }
        for(var lot:candidate.values())em.refresh(lot,LockModeType.PESSIMISTIC_READ);
        Map<String,com.posadvance.platform.inventory.internal.stock.entity.LotBalance> lotBalances=lockLots(candidate.keySet(),h);
        var expiredRemaining=expiredLotRemaining(h.getMerchantId(),h.getStoreId(),candidate.keySet(),Instant.now());
        Map<String,com.posadvance.platform.product.api.ProductConfigurationApi.Snapshot> originCache=new HashMap<>();
        var now=java.time.LocalDateTime.now();
        for(var line:requested){var c=configs.get(line.sourceLineId());if(c.trackingMode()==InventoryTrackingMode.TRACKED)continue;
            if(!Set.of("FIFO","FEFO").contains(c.pickingPolicy()))throw error("RESERVATION_EXPLICIT_PICKING_POLICY_REQUIRED",HttpStatus.CONFLICT);
            Comparator<com.posadvance.platform.inventory.internal.stock.entity.StockLot> order=Comparator.comparing(com.posadvance.platform.inventory.internal.stock.entity.StockLot::getReceivedAt,Comparator.nullsLast(Comparator.naturalOrder()));
            if("FEFO".equals(c.pickingPolicy()))order=Comparator.comparing(com.posadvance.platform.inventory.internal.stock.entity.StockLot::getExpiryAt,Comparator.nullsLast(Comparator.naturalOrder())).thenComparing(order);
            var remaining=line.quantity();
            for(var lot:candidate.values().stream().filter(l->line.productId().equals(l.getMerchantProductId()) && "ACTIVE".equals(l.getStatus()) && (l.getExpiryAt()==null || l.getExpiryAt().isAfter(now))).sorted(order.thenComparing(com.posadvance.platform.inventory.internal.stock.entity.StockLot::getLotId)).toList()){
                var b=lotBalances.get(lot.getLotId());if(b==null)continue;
                if(lot.getConfigurationId()==null || b.getConfigurationId()==null || !lot.getConfigurationId().equals(b.getConfigurationId()))continue;
                var origin=originCache.computeIfAbsent(line.productId()+":"+lot.getConfigurationId(),
                        key->configurations().historical(h.getMerchantId(),h.getStoreId(),line.productId(),lot.getConfigurationId()));
                if(origin.trackingMode()!=c.trackingMode() || !origin.unitCode().equals(c.unitCode()))continue;
                // reserved_qty con gom hold het han chua duoc job don; tru phan do
                // de suat cuoi khong bi chan boi reservation da qua expiresAt.
                var available=b.getOnHandQty().subtract(b.getReservedQty()
                        .subtract(expiredRemaining.getOrDefault(lot.getLotId(),BigDecimal.ZERO)));
                if(available.signum()<0)throw error("RESERVATION_LOT_CAPACITY_DRIFT",HttpStatus.CONFLICT);var take=remaining.min(available);if(take.signum()==0)continue;
                b.setReservedQty(b.getReservedQty().add(take));var a=new InventoryHoldLot();a.setId(UUID.randomUUID());a.setReservationId(h.getId());a.setSourceLineId(line.sourceLineId());a.setConfigurationId(line.configurationId());a.setProductId(line.productId());a.setLotId(lot.getLotId());a.setQuantity(take);a.setPickingPolicy(c.pickingPolicy());em.persist(a);remaining=remaining.subtract(take);if(remaining.signum()==0)break;
            }
            if(remaining.signum()!=0)throw error("RESERVATION_INSUFFICIENT_LOTS",HttpStatus.CONFLICT);
        }em.flush();
    }
    private Map<String,com.posadvance.platform.inventory.internal.stock.entity.LotBalance> lockLots(Collection<String> ids,InventoryHoldHeader h){
        Map<String,com.posadvance.platform.inventory.internal.stock.entity.LotBalance> result=new TreeMap<>();
        for(var id:new TreeSet<>(ids)){
            var b=em.createQuery("select b from LotBalance b where b.lotId=:id",com.posadvance.platform.inventory.internal.stock.entity.LotBalance.class).setParameter("id",id).setLockMode(LockModeType.PESSIMISTIC_WRITE).getResultStream().findFirst().orElse(null);
            if(b!=null){em.refresh(b,LockModeType.PESSIMISTIC_WRITE);if(!h.getMerchantId().equals(b.getMerchantId()) || !h.getStoreId().equals(b.getStoreId()))throw denied();result.put(id,b);}
        }return result;
    }
    private void releaseLotsRemaining(InventoryHoldHeader h,List<InventoryHoldTransition> existing){
        var allocations=allocations(h.getId());validateAllocations(h,view(h).lines(),allocations);var locked=lockLots(allocations.stream().map(InventoryHoldLot::getLotId).toList(),h);
        Map<UUID,BigDecimal> skipByLine=new HashMap<>();
        for(var t:existing)skipByLine.merge(t.getSourceLineId(),t.getQuantity(),BigDecimal::add);
        for(var a:allocations){
            BigDecimal skip=skipByLine.getOrDefault(a.getSourceLineId(),BigDecimal.ZERO);
            BigDecimal skipped=skip.min(a.getQuantity());
            skipByLine.put(a.getSourceLineId(),skip.subtract(skipped));
            BigDecimal rem=a.getQuantity().subtract(skipped);
            if(rem.signum()==0)continue;
            var b=locked.get(a.getLotId());
            if(b==null || !a.getProductId().equals(b.getMerchantProductId()) || b.getReservedQty().compareTo(rem)<0)throw error("RESERVATION_LOT_EVIDENCE_DRIFT",HttpStatus.CONFLICT);
            b.setReservedQty(b.getReservedQty().subtract(rem));
        }
    }
    private com.posadvance.platform.inventory.internal.domain.InventoryValuation.IssueCost computeDec09IssueCost(
            com.posadvance.platform.inventory.internal.domain.InventoryValuation.Method method,
            InventoryBalance balance,
            List<com.posadvance.platform.inventory.internal.domain.InventoryValuation.CostLayer> allocatedLayers,
            BigDecimal quantity){
        if(allocatedLayers.isEmpty() || method==com.posadvance.platform.inventory.internal.domain.InventoryValuation.Method.MOVING_WEIGHTED_AVERAGE){
            // TRACKED không theo lô hoặc Moving WAC dùng giá vốn bình quân gia quyền hiện hành trên balance.
            if(balance.getAverageUnitCost()==null || balance.getAverageUnitCost().signum()<0)
                throw error("RESERVATION_COST_EVIDENCE_INVALID",HttpStatus.CONFLICT);
            var layers=List.of(new com.posadvance.platform.inventory.internal.domain.InventoryValuation.CostLayer(
                    null,quantity,balance.getAverageUnitCost(),null));
            return com.posadvance.platform.inventory.internal.domain.InventoryValuation.issue(method,layers,quantity,null);
        }
        if(method==com.posadvance.platform.inventory.internal.domain.InventoryValuation.Method.SPECIFIC_IDENTIFICATION && allocatedLayers.size()>1){
            var parts=allocatedLayers.stream().map(l->com.posadvance.platform.inventory.internal.domain.InventoryValuation.issue(
                    method,allocatedLayers,l.quantity(),l.lotId())).toList();
            var cogs=parts.stream().map(com.posadvance.platform.inventory.internal.domain.InventoryValuation.IssueCost::lineCogs).reduce(BigDecimal.ZERO,BigDecimal::add);
            return new com.posadvance.platform.inventory.internal.domain.InventoryValuation.IssueCost(method,quantity,
                    cogs.divide(quantity,4,RoundingMode.HALF_UP),cogs,parts.stream().flatMap(x->x.allocations().stream()).toList(),false);
        }
        return com.posadvance.platform.inventory.internal.domain.InventoryValuation.issue(method,allocatedLayers,quantity,
                allocatedLayers.getFirst().lotId());
    }
    private void releaseLots(InventoryHoldHeader h){
        var allocations=allocations(h.getId());validateAllocations(h,view(h).lines(),allocations);var locked=lockLots(allocations.stream().map(InventoryHoldLot::getLotId).toList(),h);
        for(var a:allocations){var b=locked.get(a.getLotId());if(b==null || !a.getProductId().equals(b.getMerchantProductId()) || b.getReservedQty().compareTo(a.getQuantity())<0)throw error("RESERVATION_LOT_EVIDENCE_DRIFT",HttpStatus.CONFLICT);b.setReservedQty(b.getReservedQty().subtract(a.getQuantity()));}
    }
    private void consumeOwned(InventoryHoldHeader h,List<Line> requested,Map<String,InventoryBalance> locked,UUID order){
        var allocations=allocations(h.getId());validateAllocations(h,requested,allocations);var lots=new TreeMap<String,com.posadvance.platform.inventory.internal.stock.entity.StockLot>();
        for(var id:new TreeSet<>(allocations.stream().map(InventoryHoldLot::getLotId).toList())){var lot=em.find(com.posadvance.platform.inventory.internal.stock.entity.StockLot.class,id,LockModeType.PESSIMISTIC_READ);if(lot==null)throw error("RESERVATION_LOT_MISSING",HttpStatus.CONFLICT);em.refresh(lot,LockModeType.PESSIMISTIC_READ);lots.put(id,lot);}
        var lotBalances=lockLots(lots.keySet(),h);var now=java.time.LocalDateTime.now();
        var reservedByProduct=reservedQuery.activeReserved(h.getMerchantId(),List.of(h.getStoreId()),
                requested.stream().map(Line::productId).collect(java.util.stream.Collectors.toSet()))
                .getOrDefault(h.getStoreId(),Map.of());
        for(var line:requested){var b=locked.get(line.productId());var reserved=reservedByProduct.getOrDefault(line.productId(),BigDecimal.ZERO);
            // Consume our allocation directly, preserving all other HELD. Never invoke the generic outgoing writer here.
            if(b.getOnHandQty().compareTo(reserved)<0 || b.getAverageUnitCost()==null || b.getAverageUnitCost().signum()<0)throw error("RESERVATION_CAPACITY_OR_COST_DRIFT",HttpStatus.CONFLICT);
        }
        for(var a:allocations){var lot=lots.get(a.getLotId());var b=lotBalances.get(a.getLotId());
            if(lot==null || b==null || !h.getMerchantId().equals(lot.getMerchantId()) || !h.getStoreId().equals(lot.getStoreId()) || !a.getProductId().equals(lot.getMerchantProductId()) || !a.getProductId().equals(b.getMerchantProductId())
                || !"ACTIVE".equals(lot.getStatus()) || (lot.getExpiryAt()!=null && !lot.getExpiryAt().isAfter(now)) || b.getReservedQty().compareTo(a.getQuantity())<0 || b.getOnHandQty().compareTo(b.getReservedQty())<0)
                throw error("RESERVATION_ORIGINAL_LOT_UNAVAILABLE",HttpStatus.CONFLICT);
            b.setReservedQty(b.getReservedQty().subtract(a.getQuantity()));b.setOnHandQty(b.getOnHandQty().subtract(a.getQuantity()));
        }
        // Costing DEC-09 tách khỏi picking FEFO/FIFO: lớp giá lấy từ lô đã phân bổ vật lý,
        // phương pháp định giá quyết định cách tính COGS và được ghi vào movement bất biến.
        var method=com.posadvance.platform.inventory.internal.domain.InventoryValuation.Method.parse(valuationMethod);
        for(var line:requested){var b=locked.get(line.productId());
            var lineAllocations=allocations.stream().filter(a->line.sourceLineId().equals(a.getSourceLineId())).toList();
            var allocatedLayers=lineAllocations.stream().map(a->{var lot=lots.get(a.getLotId());
                return new com.posadvance.platform.inventory.internal.domain.InventoryValuation.CostLayer(
                    a.getLotId(),a.getQuantity(),lot.getUnitCost(),
                    lot.getReceivedAt()==null?null:lot.getReceivedAt().atZone(java.time.ZoneId.systemDefault()).toInstant());}).toList();
            var layers=allocatedLayers.isEmpty()
                ? List.of(new com.posadvance.platform.inventory.internal.domain.InventoryValuation.CostLayer(
                    null,b.getOnHandQty(),b.getAverageUnitCost(),null))
                : allocatedLayers;
            com.posadvance.platform.inventory.internal.domain.InventoryValuation.IssueCost issue;
            if(method==com.posadvance.platform.inventory.internal.domain.InventoryValuation.Method.SPECIFIC_IDENTIFICATION && lineAllocations.size()>1){
                // Định danh cụ thể nhiều lô: cộng COGS từng lô đã phân bổ, không trộn giá lô khác.
                var parts=lineAllocations.stream().map(a->com.posadvance.platform.inventory.internal.domain.InventoryValuation.issue(
                    method,layers,a.getQuantity(),a.getLotId())).toList();
                var cogs=parts.stream().map(com.posadvance.platform.inventory.internal.domain.InventoryValuation.IssueCost::lineCogs).reduce(BigDecimal.ZERO,BigDecimal::add);
                issue=new com.posadvance.platform.inventory.internal.domain.InventoryValuation.IssueCost(method,line.quantity(),
                    cogs.divide(line.quantity(),4,RoundingMode.HALF_UP),cogs,parts.stream().flatMap(x->x.allocations().stream()).toList(),false);
            }else{
                issue=com.posadvance.platform.inventory.internal.domain.InventoryValuation.issue(method,layers,line.quantity(),
                    lineAllocations.isEmpty()?null:lineAllocations.getFirst().getLotId());
            }
            var unit=issue.unitCost();var costingMethod=method.name()+(issue.provisional()?"_PROVISIONAL":"");
            var m=new com.posadvance.platform.inventory.internal.inventory.entity.InventoryMovement();m.setMerchantId(h.getMerchantId());m.setStoreId(h.getStoreId());m.setMerchantProductId(line.productId());m.setMovementType(com.posadvance.platform.inventory.internal.inventory.enums.MovementType.SALE);
            m.setQuantityDelta(line.quantity().negate());m.setUnitCost(unit);m.setLineCogs(issue.lineCogs());m.setCostingMethod(costingMethod);m.setConfigurationId(line.configurationId());m.setReservationId(h.getId());
            m.setUnitCode(line.unitCode());m.setTransactionQuantity(line.transactionQuantity()==null?null:line.transactionQuantity().negate());m.setConversionRate(line.conversionRate());m.setBaseUnitCode(line.baseUnitCode());m.setLotId(lineAllocations.size()==1?lineAllocations.getFirst().getLotId():null);
            m.setSourceType("POS_SALE");m.setSourceId(order.toString());m.setSourceLineId(line.sourceLineId().toString());m.setIdempotencyKey("RSV_SALE_"+h.getId()+"_"+line.sourceLineId());m.setOccurredAt(now);movements.save(m);b.setOnHandQty(b.getOnHandQty().subtract(line.quantity()));
        }em.flush();
    }
    private void validateAllocations(InventoryHoldHeader h,List<Line> requested,List<InventoryHoldLot> allocations){
        for(var a:allocations)if(requested.stream().noneMatch(l->l.sourceLineId().equals(a.getSourceLineId()) && l.productId().equals(a.getProductId()) && Objects.equals(l.configurationId(),a.getConfigurationId())))throw error("RESERVATION_LOT_SCOPE_DRIFT",HttpStatus.CONFLICT);
        for(var l:requested){var config=configurations().historical(h.getMerchantId(),h.getStoreId(),l.productId(),l.configurationId());
            var total=allocations.stream().filter(a->l.sourceLineId().equals(a.getSourceLineId())).map(InventoryHoldLot::getQuantity).reduce(BigDecimal.ZERO,BigDecimal::add);
            if(config.trackingMode()==InventoryTrackingMode.TRACKED?total.signum()!=0:total.compareTo(l.quantity())!=0)throw error("RESERVATION_LOT_QUANTITY_DRIFT",HttpStatus.CONFLICT);
        }
    }
    private List<Cost> costEvidence(State state){
        var rows=movements.findBySourceTypeAndSourceId("POS_SALE",state.orderId().toString());var allocations=allocations(state.id());List<Cost> result=new ArrayList<>();
        for(var l:state.lines()){var matches=rows.stream().filter(m->state.id().equals(m.getReservationId()) && l.sourceLineId().toString().equals(m.getSourceLineId()) && l.productId().equals(m.getMerchantProductId()) && state.merchantId().equals(m.getMerchantId()) && state.storeId().equals(m.getStoreId()) && m.getMovementType()==com.posadvance.platform.inventory.internal.inventory.enums.MovementType.SALE).toList();
            if(matches.size()!=1)throw error("RESERVATION_COST_EVIDENCE_INVALID",HttpStatus.CONFLICT);var m=matches.getFirst();
            if(!same(m.getQuantityDelta(),l.quantity().negate()) || !Objects.equals(m.getConfigurationId(),l.configurationId()) || m.getUnitCost()==null || m.getUnitCost().signum()<0 || m.getLineCogs()==null || m.getCostingMethod()==null || m.getCostingMethod().isBlank() || !same(m.getLineCogs(),m.getUnitCost().multiply(l.quantity()).setScale(4,RoundingMode.HALF_UP)))throw error("RESERVATION_COST_EVIDENCE_INVALID",HttpStatus.CONFLICT);
            result.add(new Cost(l.sourceLineId(),l.productId(),l.configurationId(),l.quantity(),m.getUnitCost(),m.getLineCogs(),m.getCostingMethod(),m.getId(),allocations.stream().filter(a->l.sourceLineId().equals(a.getSourceLineId())).map(a->new Lot(a.getLotId(),a.getQuantity(),a.getPickingPolicy())).toList()));
        }return List.copyOf(result);
    }
    private State view(InventoryHoldHeader h){return new State(h.getId(),h.getMerchantId(),h.getStoreId(),h.getReferenceType(),h.getReferenceId(),h.getReferenceVersion(),h.getStatus(),h.getVersion(),h.getOrderId(),h.getCreatedAt(),h.getExpiresAt(),lines.findByReservationIdOrderBySourceLineId(h.getId()).stream().map(l->new Line(l.getSourceLineId(),l.getProductId(),l.getQuantity(),l.getConfigurationId(),l.getUnitCode(),l.getTransactionQuantity(),l.getConversionRate(),l.getBaseUnitCode())).toList());}
    private static List<Line> normalize(List<Line> input){if(input==null || input.isEmpty() || input.size()>100)throw error("RESERVATION_INVALID_LINES",HttpStatus.BAD_REQUEST);Set<UUID> seen=new HashSet<>();List<Line> result=new ArrayList<>();for(var l:input){if(l==null || l.sourceLineId()==null || !seen.add(l.sourceLineId()) || blank(l.productId()) || l.quantity()==null || l.quantity().signum()<=0 || l.quantity().stripTrailingZeros().scale()>4 || (long)l.quantity().precision()-l.quantity().scale()>15)throw error("RESERVATION_INVALID_LINES",HttpStatus.BAD_REQUEST);
            boolean anySnapshot=l.unitCode()!=null || l.transactionQuantity()!=null || l.conversionRate()!=null || l.baseUnitCode()!=null;
            if(anySnapshot){
                // Snapshot don vi all-or-none (V5_149): du bon truong, he so >= 1,
                // quantity co so khop transactionQuantity x conversionRate scale 4.
                if(blank(l.unitCode()) || blank(l.baseUnitCode()) || l.transactionQuantity()==null
                        || l.transactionQuantity().signum()<=0 || l.transactionQuantity().stripTrailingZeros().scale()>4
                        || l.conversionRate()==null || l.conversionRate().compareTo(BigDecimal.ONE)<0
                        || l.conversionRate().stripTrailingZeros().scale()>6)
                    throw error("RESERVATION_INVALID_UNIT_SNAPSHOT",HttpStatus.BAD_REQUEST);
                var expectedBase=l.transactionQuantity().multiply(l.conversionRate()).setScale(4,RoundingMode.HALF_UP);
                if(expectedBase.compareTo(l.quantity().setScale(4,RoundingMode.UNNECESSARY))!=0)
                    throw error("RESERVATION_INVALID_UNIT_SNAPSHOT",HttpStatus.BAD_REQUEST);
            }
            result.add(new Line(l.sourceLineId(),l.productId(),l.quantity().setScale(4,RoundingMode.UNNECESSARY),l.configurationId(),
                    l.unitCode(),l.transactionQuantity()==null?null:l.transactionQuantity().setScale(4,RoundingMode.UNNECESSARY),
                    l.conversionRate(),l.baseUnitCode()));}result.sort(Comparator.comparing(l->l.sourceLineId().toString()));return List.copyOf(result);}
    private record LegacyLine(UUID sourceLineId,String productId,BigDecimal quantity,UUID configurationId) {}
    private String hash(Hold c,List<Line> lines){try{
        // Giu nguyen dang hash truoc 6A-2 cho payload khong snapshot/expiresAt
        // de retry hold cu van khop; phan tu phu chi xuat hien khi caller moi
        // truyen snapshot don vi hoac han tuong minh.
        var legacy=lines.stream().map(l->new LegacyLine(l.sourceLineId(),l.productId(),l.quantity(),l.configurationId())).toList();
        boolean extended=c.expiresAt()!=null || lines.stream().anyMatch(l->l.unitCode()!=null);
        var payload=extended
                ? List.of(c.merchantId(),c.storeId(),c.referenceType(),c.referenceId().toString(),c.referenceVersion(),legacy,
                        String.valueOf(c.expiresAt()),lines)
                : List.of(c.merchantId(),c.storeId(),c.referenceType(),c.referenceId().toString(),c.referenceVersion(),legacy);
        var text=mapper.writeValueAsString(payload);
        return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(text.getBytes(java.nio.charset.StandardCharsets.UTF_8)));}catch(Exception ex){throw new IllegalArgumentException("RESERVATION_PAYLOAD_INVALID");}}
    private static boolean badKey(String s){return blank(s) || s.length()>120;}
    private static boolean blank(String s){return s==null || s.isBlank() || s.length()>255;}
    private static boolean same(BigDecimal a,BigDecimal b){return a!=null && b!=null && a.compareTo(b)==0;}
    private static BusinessException denied(){return error("RESERVATION_ACCESS_DENIED",HttpStatus.FORBIDDEN);}
    private static BusinessException error(String code,HttpStatus status){return new BusinessException(code,status);}
}
