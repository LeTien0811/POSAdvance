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
    /**
     * Tim khach hien huu chi doc 6B-1-BE: tu khoa mot phan theo ten
     * (chuan hoa nhu lookup) hoac SDT (chi lay chu so, +84/84 dau
     * chuyen ve 0). Khong tao khach, khong gop theo SDT; cung SDT
     * khac ten van la cac dong rieng de thu ngan chon dung nguoi.
     */
    @Override @Transactional(readOnly=true)
    public SearchPage searchExisting(String merchantId,String keyword,int page,int size){
        if(merchantId==null||merchantId.isBlank())
            throw new BusinessException("CUSTOMER_MERCHANT_REQUIRED",HttpStatus.BAD_REQUEST);
        if(page<0||size<1||size>100)
            throw new BusinessException("CUSTOMER_SEARCH_INVALID_PAGE",HttpStatus.BAD_REQUEST);
        String raw=keyword==null?"":keyword.trim();
        if(raw.length()>100)
            throw new BusinessException("CUSTOMER_SEARCH_KEYWORD_TOO_LONG",HttpStatus.BAD_REQUEST);
        String nameKeyword=raw.isEmpty()?"":Normalizer.normalize(
            raw.replaceAll("\\s+"," "),Normalizer.Form.NFC)
            .toLowerCase(Locale.ROOT).replaceAll("[%_\\\\]","");
        String digits=raw.replaceAll("[^0-9]","");
        String phoneKeyword=digits.startsWith("84")&&digits.length()>2
            ? "0"+digits.substring(2) : digits;
        // Tu khoa toan chu: khong loc theo SDT (digits rong hoac qua ngan).
        if(phoneKeyword.length()<3) phoneKeyword="";
        var result=repo.searchExisting(merchantId,nameKeyword,phoneKeyword,
            org.springframework.data.domain.PageRequest.of(page,size));
        return new SearchPage(result.getContent().stream().map(c->view(c,false)).toList(),
            result.getTotalElements(),result.getNumber(),result.getSize());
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
