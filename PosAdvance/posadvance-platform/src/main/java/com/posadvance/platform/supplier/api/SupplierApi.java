package com.posadvance.platform.supplier.api;
import java.util.*; 
/** Nhà cung cấp độc lập với khách hàng (DEC-10), phạm vi Merchant. */
public interface SupplierApi {
    record SupplierView(UUID id,String merchantId,String name,String phone,String taxCode,String status) {}
    SupplierView create(String merchantId,String name,String phone,String taxCode);
    List<SupplierView> list(String merchantId);
    SupplierView deactivate(String merchantId,UUID supplierId);
}
