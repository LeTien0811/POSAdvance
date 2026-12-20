package com.posadvance.platform.customer.internal;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.customer.api.CustomerApi;
import java.util.*;
import org.junit.jupiter.api.Test;
/** DEC-10 (NOT_RUN): chuẩn hóa, không gộp phone-only, tạo chỉ khi xác nhận, scope Merchant. */
class CustomerServiceTest {
    @Test void phoneNormalizationAndNoPhoneOnlyMerge(){
        var repo=mock(CustomerProfileRepository.class);
        var existing=new CustomerProfile("m1","Nguyễn Văn A","nguyễn văn a","0901234567","0901234567");
        when(repo.findByMerchantIdAndNormalizedNameAndNormalizedPhone(eq("m1"),anyString(),eq("0901234567")))
            .thenReturn(List.of());
        when(repo.findByMerchantIdAndNormalizedPhone("m1","0901234567")).thenReturn(List.of(existing));
        when(repo.save(any())).thenAnswer(i->i.getArgument(0));
        var svc=new CustomerService(repo);
        var created=svc.resolveOrCreate("m1","Trần Thị B","+84 901 234 567",true);
        assertNotEquals(existing.getId(),created.id());
        assertTrue(created.ambiguousPhone());
    }
    @Test void createRequiresConfirmationAndNamePhone(){
        var svc=new CustomerService(mock(CustomerProfileRepository.class));
        assertThrows(BusinessException.class,()->svc.resolveOrCreate("m1","A","0901234567",false));
        assertThrows(BusinessException.class,()->svc.resolveOrCreate("m1"," ","0901234567",true));
        assertThrows(BusinessException.class,()->svc.resolveOrCreate("m1","A","123",true));
    }

    private CustomerService posSvc(CustomerProfileRepository repo){
        var svc=new CustomerService(repo);
        var em=mock(jakarta.persistence.EntityManager.class);
        var q=mock(jakarta.persistence.Query.class);
        when(em.createNativeQuery(anyString())).thenReturn(q);
        when(q.setParameter(eq(1),anyString())).thenReturn(q);
        svc.advisoryLockEntityManager(em);
        return svc;
    }
    @Test void posLookupStatesAndNormalization(){
        var repo=mock(CustomerProfileRepository.class);
        var existing=new CustomerProfile("m1","Nguyễn Văn A","nguyễn văn a","0901234567","0901234567");
        when(repo.findByMerchantIdAndNormalizedNameAndNormalizedPhone("m1","nguyễn văn a","0901234567"))
            .thenReturn(List.of(existing));
        when(repo.findByMerchantIdAndNormalizedPhone("m1","0901234567")).thenReturn(List.of(existing));
        var svc=posSvc(repo);
        var exact=svc.lookupForPosDebt("m1","  NGUYỄN   Văn A ","+84 901 234 567");
        assertEquals(CustomerApi.PosLookupState.EXACT_MATCH,exact.state());
        assertEquals(existing.getId(),exact.customers().get(0).id());
        // Trùng SĐT khác tên: hiện tên đã lưu, không tạo khách khi tra cứu.
        when(repo.findByMerchantIdAndNormalizedNameAndNormalizedPhone("m1","trần thị b","0901234567"))
            .thenReturn(List.of());
        var diff=svc.lookupForPosDebt("m1","Trần Thị B","0901234567");
        assertEquals(CustomerApi.PosLookupState.PHONE_EXISTS_DIFFERENT_NAME,diff.state());
        assertEquals("Nguyễn Văn A",diff.customers().get(0).name());
        // Số mới: NOT_FOUND bình thường, tuyệt đối không save.
        when(repo.findByMerchantIdAndNormalizedNameAndNormalizedPhone("m1","trần thị b","0912345678"))
            .thenReturn(List.of());
        when(repo.findByMerchantIdAndNormalizedPhone("m1","0912345678")).thenReturn(List.of());
        assertEquals(CustomerApi.PosLookupState.NOT_FOUND,
            svc.lookupForPosDebt("m1","Trần Thị B","84912345678").state());
        verify(repo,never()).save(any()); verify(repo,never()).saveAndFlush(any());
        // Thiếu tên / SĐT sai bị chặn rõ ràng.
        assertThrows(BusinessException.class,()->svc.lookupForPosDebt("m1"," ","0901234567"));
        assertThrows(BusinessException.class,()->svc.lookupForPosDebt("m1","A","123"));
    }
    @Test void posResolveCreatesOnceAndBlocksDifferentName(){
        var repo=mock(CustomerProfileRepository.class);
        var em=mock(jakarta.persistence.EntityManager.class);
        var lockQuery=mock(jakarta.persistence.Query.class);
        when(em.createNativeQuery(contains("pg_advisory_xact_lock"))).thenReturn(lockQuery);
        when(lockQuery.setParameter(eq(1),anyString())).thenReturn(lockQuery);
        var svc=new CustomerService(repo); svc.advisoryLockEntityManager(em);
        when(repo.findByMerchantIdAndNormalizedNameAndNormalizedPhone("m1","trần thị b","0912345678"))
            .thenReturn(List.of());
        when(repo.findByMerchantIdAndNormalizedPhone("m1","0912345678")).thenReturn(List.of());
        when(repo.saveAndFlush(any())).thenAnswer(i->i.getArgument(0));
        var created=svc.resolveForPosDebt("m1","Trần Thị B","+84912345678");
        assertTrue(created.created()); assertEquals("0912345678",created.phone());
        // Khóa advisory theo đúng (merchantId, SĐT chuẩn hóa) trong transaction.
        verify(em).createNativeQuery(contains("pg_advisory_xact_lock"));
        verify(lockQuery,atLeastOnce()).setParameter(1,"posadvance:pos-customer-debt:m1:0912345678");
        // Bấm lại khi đã có khách đúng tên+SĐT: trả khách cũ, không tạo trùng.
        var saved=new CustomerProfile("m1","Trần Thị B","trần thị b","0912345678","0912345678");
        when(repo.findByMerchantIdAndNormalizedNameAndNormalizedPhone("m1","trần thị b","0912345678"))
            .thenReturn(List.of(saved));
        var again=svc.resolveForPosDebt("m1","trần thị b","0912345678");
        assertFalse(again.created()); assertEquals(saved.getId(),again.customerId());
        // Trùng SĐT khác tên: 409 kèm tên đã lưu, không tạo khách trùng số.
        when(repo.findByMerchantIdAndNormalizedNameAndNormalizedPhone("m1","lê văn c","0912345678"))
            .thenReturn(List.of());
        when(repo.findByMerchantIdAndNormalizedPhone("m1","0912345678")).thenReturn(List.of(saved));
        var ex=assertThrows(BusinessException.class,
            ()->svc.resolveForPosDebt("m1","Lê Văn C","0912345678"));
        assertEquals("POS_CUSTOMER_PHONE_EXISTS_DIFFERENT_NAME",ex.getErrorCode());
        assertEquals("Trần Thị B",ex.getDetails().get("savedName"));
        verify(repo,times(1)).saveAndFlush(any());
    }
    @Test void posResolveAmbiguousExactBlocked(){
        var repo=mock(CustomerProfileRepository.class);
        var a=new CustomerProfile("m1","Nguyễn Văn A","nguyễn văn a","0901234567","0901234567");
        var b=new CustomerProfile("m1","Nguyễn Văn A","nguyễn văn a","0901234567","0901234567");
        when(repo.findByMerchantIdAndNormalizedNameAndNormalizedPhone("m1","nguyễn văn a","0901234567"))
            .thenReturn(List.of(a,b));
        var svc=posSvc(repo);
        assertEquals(CustomerApi.PosLookupState.AMBIGUOUS_MATCH,
            svc.lookupForPosDebt("m1","Nguyễn Văn A","0901234567").state());
        var ex=assertThrows(BusinessException.class,
            ()->svc.resolveForPosDebt("m1","Nguyễn Văn A","0901234567"));
        assertEquals("CUSTOMER_AMBIGUOUS_MATCH",ex.getErrorCode());
        verify(repo,never()).saveAndFlush(any());
    }
}
