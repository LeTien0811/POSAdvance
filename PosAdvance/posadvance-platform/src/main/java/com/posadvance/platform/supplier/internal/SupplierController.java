package com.posadvance.platform.supplier.internal;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.supplier.api.SupplierApi;
import java.util.*; import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api/v1/suppliers")
public class SupplierController {
    private final SupplierApi suppliers; private final CurrentActorContextProvider actors;
    public SupplierController(SupplierApi suppliers,CurrentActorContextProvider actors){
        this.suppliers=suppliers;this.actors=actors;
    }
    public record CreateRequest(String name,String phone,String taxCode) {}
    @PostMapping @RequirePermission(action="SUPPLIER_OPERATION",resourceType="SUPPLIER")
    public SupplierApi.SupplierView create(@RequestBody CreateRequest r){
        return suppliers.create(actors.current().merchantId(),r.name(),r.phone(),r.taxCode());
    }
    @GetMapping @RequirePermission(action="SUPPLIER_DIRECTORY",resourceType="SUPPLIER")
    public List<SupplierApi.SupplierView> list(){ return suppliers.list(actors.current().merchantId()); }
    @PostMapping("/{id}/deactivate") @RequirePermission(action="SUPPLIER_OPERATION",resourceType="SUPPLIER")
    public SupplierApi.SupplierView deactivate(@PathVariable UUID id){
        return suppliers.deactivate(actors.current().merchantId(),id);
    }
}
