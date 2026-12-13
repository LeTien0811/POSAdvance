package com.posadvance.platform.supplier.internal;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.supplier.api.SupplierApi;
import java.util.*; import org.springframework.http.HttpStatus; import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
@Service
public class SupplierService implements SupplierApi {
    private final SupplierProfileRepository repo;
    public SupplierService(SupplierProfileRepository repo){this.repo=repo;}
    private SupplierView view(SupplierProfile s){
        return new SupplierView(s.getId(),s.getMerchantId(),s.getName(),s.getPhone(),s.getTaxCode(),s.getStatus());
    }
    @Override @Transactional public SupplierView create(String merchantId,String name,String phone,String taxCode){
        if(name==null||name.isBlank()) throw new BusinessException("SUPPLIER_NAME_REQUIRED",HttpStatus.BAD_REQUEST);
        return view(repo.save(new SupplierProfile(merchantId,name.trim(),phone,taxCode)));
    }
    @Override @Transactional(readOnly=true) public List<SupplierView> list(String merchantId){
        return repo.findByMerchantIdOrderByNameAsc(merchantId).stream().map(this::view).toList();
    }
    @Override @Transactional public SupplierView deactivate(String merchantId,UUID supplierId){
        var s=repo.findByIdAndMerchantId(supplierId,merchantId)
            .orElseThrow(()->new BusinessException("SUPPLIER_NOT_FOUND",HttpStatus.NOT_FOUND));
        s.deactivate(); return view(repo.save(s));
    }
}
