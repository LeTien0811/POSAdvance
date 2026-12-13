package com.posadvance.platform.customer.internal;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.customer.api.CustomerApi;
import org.springframework.web.bind.annotation.*;
/** API khách hàng; Merchant từ WorkingContext, không tin tenant client khai. */
@RestController @RequestMapping("/api/v1/customers")
public class CustomerController {
    private final CustomerApi customers; private final CurrentActorContextProvider actors;
    public CustomerController(CustomerApi customers,CurrentActorContextProvider actors){
        this.customers=customers;this.actors=actors;
    }
    public record ResolveRequest(String name,String phone,boolean confirmed) {}
    @PostMapping("/lookup") @RequirePermission(action="CUSTOMER_DIRECTORY",resourceType="CUSTOMER")
    public CustomerApi.LookupResult lookup(@RequestBody ResolveRequest r){
        return customers.lookup(actors.current().merchantId(),r.name(),r.phone());
    }
    @PostMapping("/resolve") @RequirePermission(action="CUSTOMER_OPERATION",resourceType="CUSTOMER")
    public CustomerApi.CustomerView resolve(@RequestBody ResolveRequest r){
        return customers.resolveOrCreate(actors.current().merchantId(),r.name(),r.phone(),r.confirmed());
    }
}
