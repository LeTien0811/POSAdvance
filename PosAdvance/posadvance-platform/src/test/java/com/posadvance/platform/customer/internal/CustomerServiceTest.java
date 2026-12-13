package com.posadvance.platform.customer.internal;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.posadvance.platform.common.exception.BusinessException;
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
}
