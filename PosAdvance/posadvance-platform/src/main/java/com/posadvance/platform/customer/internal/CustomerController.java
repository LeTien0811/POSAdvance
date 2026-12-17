package com.posadvance.platform.customer.internal;
import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.customer.api.CustomerApi;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
/** API khách hàng; Merchant từ WorkingContext, không tin tenant client khai. */
@RestController @RequestMapping("/api/v1/customers")
public class CustomerController {
    private final CustomerApi customers; private final CurrentActorContextProvider actors;
    private final AuthorizationApi authorization;
    public CustomerController(CustomerApi customers,CurrentActorContextProvider actors,AuthorizationApi authorization){
        this.customers=customers;this.actors=actors;this.authorization=authorization;
    }
    public record ResolveRequest(String name,String phone,boolean confirmed) {}

    /**
     * Tra cứu khách hàng chỉ đọc, phạm vi Merchant của WorkingContext.
     * Thu ngân STORE có quyền bán hàng (POS_OPERATION/ORDER_CREATE) được tra cứu
     * khách của Merchant mình để gắn vào đơn, không cần quyền quản trị
     * CUSTOMER_DIRECTORY cấp Merchant và không mở quyền tạo/sửa khách. PAYMENT_DIRECTORY phục vụ sổ nợ FIN-07.
     */
    @PostMapping("/lookup")
    public CustomerApi.LookupResult lookup(@RequestBody ResolveRequest r){
        var actor=actors.current();
        boolean allowed=allowed(actor.merchantId(),actor.keycloakUserId(),"CUSTOMER_DIRECTORY")
            || allowed(actor.merchantId(),actor.keycloakUserId(),"POS_OPERATION")
            || allowed(actor.merchantId(),actor.keycloakUserId(),"ORDER_CREATE")
            || allowed(actor.merchantId(),actor.keycloakUserId(),"PAYMENT_DIRECTORY");
        if(!allowed) throw new BusinessException("Không có quyền tra cứu khách hàng",HttpStatus.FORBIDDEN);
        return customers.lookup(actor.merchantId(),r.name(),r.phone());
    }
    private boolean allowed(String merchantId,String userId,String permission){
        var decision=authorization.checkPermission(merchantId,userId,permission);
        return decision!=null && decision.allowed();
    }
    @PostMapping("/resolve") @RequirePermission(action="CUSTOMER_OPERATION",resourceType="CUSTOMER")
    public CustomerApi.CustomerView resolve(@RequestBody ResolveRequest r){
        return customers.resolveOrCreate(actors.current().merchantId(),r.name(),r.phone(),r.confirmed());
    }
}
