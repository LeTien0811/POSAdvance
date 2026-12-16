package com.posadvance.platform.customer.internal;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.customer.api.CustomerApi;
import java.text.Normalizer; import java.util.*;
import org.springframework.http.HttpStatus; import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
/** Chuẩn hóa tên/SĐT và quy tắc không gộp phone-only (DEC-10). */
@Service
public class CustomerService implements CustomerApi {
    private final CustomerProfileRepository repo;
    public CustomerService(CustomerProfileRepository repo){this.repo=repo;}
    static String normalizeName(String name){
        if(name==null||name.isBlank()) throw new BusinessException("CUSTOMER_NAME_REQUIRED",HttpStatus.BAD_REQUEST);
        return Normalizer.normalize(name.trim().replaceAll("\\s+"," "),Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
    }
    static String normalizePhone(String phone){
        if(phone==null||phone.isBlank()) throw new BusinessException("CUSTOMER_PHONE_REQUIRED",HttpStatus.BAD_REQUEST);
        String d=phone.replaceAll("[^0-9+]","");
        if(d.startsWith("+84")) d="0"+d.substring(3);
        else if(d.startsWith("84")&&d.length()==11) d="0"+d.substring(2);
        if(!d.matches("0[0-9]{8,10}")) throw new BusinessException("CUSTOMER_PHONE_INVALID",HttpStatus.BAD_REQUEST);
        return d;
    }
    private CustomerView view(CustomerProfile c,boolean amb){
        return new CustomerView(c.getId(),c.getMerchantId(),c.getName(),c.getPhone(),amb);
    }
    @Override @Transactional(readOnly=true)
    public LookupResult lookup(String merchantId,String name,String phone){
        String n=normalizeName(name), p=normalizePhone(phone);
        var exact=repo.findByMerchantIdAndNormalizedNameAndNormalizedPhone(merchantId,n,p);
        var samePhone=repo.findByMerchantIdAndNormalizedPhone(merchantId,p).stream()
            .filter(c->exact.stream().noneMatch(e->e.getId().equals(c.getId()))).toList();
        boolean amb=!samePhone.isEmpty();
        return new LookupResult(exact.stream().map(c->view(c,amb)).toList(),
                                samePhone.stream().map(c->view(c,true)).toList());
    }
    @Override @Transactional(readOnly=true)
    public boolean existsForMerchant(String merchantId,UUID customerId){
        return merchantId!=null && customerId!=null && repo.existsByIdAndMerchantId(customerId,merchantId);
    }
    @Override @Transactional
    public CustomerView resolveOrCreate(String merchantId,String name,String phone,boolean confirmed){
        String n=normalizeName(name), p=normalizePhone(phone);
        var exact=repo.findByMerchantIdAndNormalizedNameAndNormalizedPhone(merchantId,n,p);
        if(exact.size()>1) throw new BusinessException("CUSTOMER_AMBIGUOUS_MATCH",HttpStatus.CONFLICT);
        if(exact.size()==1) return view(exact.get(0),false);
        if(!confirmed) throw new BusinessException("CUSTOMER_CREATE_CONFIRMATION_REQUIRED",HttpStatus.CONFLICT);
        // Cùng SĐT khác tên là khách khác: tạo mới, không gộp phone-only.
        return view(repo.save(new CustomerProfile(merchantId,name.trim(),n,phone.trim(),p)),
                    !repo.findByMerchantIdAndNormalizedPhone(merchantId,p).isEmpty());
    }
}
