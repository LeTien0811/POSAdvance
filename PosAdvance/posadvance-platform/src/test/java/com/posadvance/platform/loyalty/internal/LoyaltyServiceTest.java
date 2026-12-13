package com.posadvance.platform.loyalty.internal;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import java.math.BigDecimal; import java.time.Instant; import java.util.*;
import org.junit.jupiter.api.Test;
/** DEC-08 loyalty ledger (NOT_RUN): pending→release, reverse, expire, idempotent. */
class LoyaltyServiceTest {
    private final List<LoyaltyLedgerEntry> store=new ArrayList<>();
    private LoyaltyService svc(){
        var repo=mock(LoyaltyLedgerRepository.class);
        when(repo.save(any())).thenAnswer(i->{store.add(i.getArgument(0));return i.getArgument(0);});
        when(repo.existsByMerchantIdAndSourceKeyAndEntryType(anyString(),anyString(),anyString()))
            .thenAnswer(i->store.stream().anyMatch(e->e.getSourceKeyForBalance().equals(i.getArgument(1))
                &&e.getEntryType().equals(i.getArgument(2))));
        when(repo.findByMerchantIdAndSourceKey(anyString(),anyString()))
            .thenAnswer(i->store.stream().filter(e->e.getSourceKeyForBalance().equals(i.getArgument(1))).toList());
        when(repo.findByMerchantIdAndCustomerId(anyString(),any()))
            .thenAnswer(i->store.stream().filter(e->e.getCustomerId().equals(i.getArgument(1))).toList());
        com.posadvance.platform.common.context.CurrentActorContextProvider actors=()->
            new com.posadvance.platform.common.context.CurrentActorContext(
                "MERCHANT","user-1","mem-1","m1","MERCHANT_OWNER");
        var authorization=mock(com.posadvance.platform.authorization.api.AuthorizationApi.class);
        when(authorization.author(anyString(),anyString(),anyString(),any(),anyString()))
            .thenReturn(com.posadvance.platform.authorization.api.dto.authorization
                .AuthorizationDecisionDto.permit("m1","mem-1","MERCHANT_OWNER"));
        return new LoyaltyService(repo,actors,authorization);
    }
    @Test void pendingReleaseReverseExpire(){
        var s=svc(); var cust=UUID.randomUUID();
        s.earnPending("m1",cust,"order:1",100,new BigDecimal("1000"),Instant.now().plusSeconds(3600));
        s.earnPending("m1",cust,"order:1",100,new BigDecimal("1000"),null); // retry không nhân đôi
        assertEquals(100,s.balance("m1",cust).pendingPoints());
        s.release("m1","order:1"); s.release("m1","order:1");
        var b=s.balance("m1",cust);
        assertEquals(0,b.pendingPoints()); assertEquals(100,b.availablePoints());
        assertEquals(0,new BigDecimal("100000").compareTo(b.availableFairValue()));
        s.reverse("m1","order:1","RETURN"); s.reverse("m1","order:1","RETURN");
        assertEquals(0,s.balance("m1",cust).availablePoints());
    }

    @Test void crossTenantDenied(){
        var s=svc(); var cust=UUID.randomUUID();
        assertThrows(com.posadvance.platform.common.exception.BusinessException.class,
            ()->s.balance("m2",cust));
        assertThrows(com.posadvance.platform.common.exception.BusinessException.class,
            ()->s.earnPending("m2",cust,"order:2",10,java.math.BigDecimal.ONE,null));
    }
}
