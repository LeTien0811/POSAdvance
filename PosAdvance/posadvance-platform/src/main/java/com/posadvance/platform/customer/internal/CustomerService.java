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
    // EntityManager dung chung ket noi/transaction JPA de khoa advisory
    // song dung toi cuoi transaction; setter de khong vo fixture cu.
    private jakarta.persistence.EntityManager em;
    public CustomerService(CustomerProfileRepository repo){this.repo=repo;}
    @jakarta.persistence.PersistenceContext
    void advisoryLockEntityManager(jakarta.persistence.EntityManager em){this.em=em;}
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
    public Map<UUID,String> displayNames(String merchantId, Collection<UUID> ids) {
        if (merchantId == null || merchantId.isBlank() || ids == null || ids.isEmpty()) return Map.of();
        var keys = new ArrayList<>(new LinkedHashSet<>(ids));
        Map<UUID,String> names = new HashMap<>();
        for (int start = 0; start < keys.size(); start += 500) {
            repo.findNamesInMerchant(merchantId, keys.subList(start, Math.min(start + 500, keys.size())))
                    .forEach(row -> names.put(row.getId(),row.getName()));
        }
        return Map.copyOf(names);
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
    private static void requireMerchant(String merchantId){
        if(merchantId==null||merchantId.isBlank())
            throw new BusinessException("CUSTOMER_MERCHANT_REQUIRED",HttpStatus.BAD_REQUEST);
    }
    /**
     * Tra cứu khách ghi nợ tại quầy (6B-1C-BE): chỉ đọc, không tạo khách.
     * Tên so khớp sau chuẩn hóa (bỏ khoảng trắng thừa, không phân biệt
     * hoa/thường); SĐT chuẩn hóa +84/84 về 0. Khách Chuỗi khác không lộ
     * vì mọi truy vấn đều kèm merchantId từ WorkingContext đã xác minh.
     */
    @Override @Transactional(readOnly=true)
    public PosLookupResult lookupForPosDebt(String merchantId,String name,String phone){
        requireMerchant(merchantId);
        String n=normalizeName(name), p=normalizePhone(phone);
        var exact=repo.findByMerchantIdAndNormalizedNameAndNormalizedPhone(merchantId,n,p);
        if(exact.size()>1)
            return new PosLookupResult(PosLookupState.AMBIGUOUS_MATCH,
                exact.stream().map(c->view(c,true)).toList());
        if(exact.size()==1)
            return new PosLookupResult(PosLookupState.EXACT_MATCH,
                List.of(view(exact.get(0),
                    repo.findByMerchantIdAndNormalizedPhone(merchantId,p).size()>1)));
        var samePhone=repo.findByMerchantIdAndNormalizedPhone(merchantId,p);
        if(!samePhone.isEmpty())
            return new PosLookupResult(PosLookupState.PHONE_EXISTS_DIFFERENT_NAME,
                samePhone.stream().map(c->view(c,true)).toList());
        return new PosLookupResult(PosLookupState.NOT_FOUND,List.of());
    }
    /**
     * Tạo/lấy khách khi bấm Tạo & gắn khách để ghi nợ (6B-1C-BE).
     * Máy chủ tra lại tại thời điểm ghi, không tin kết quả tra cứu cũ:
     * trùng tên+SĐT chuẩn hóa trả khách cũ; trùng SĐT khác tên chặn 409
     * kèm tên đã lưu, không tạo trùng số; số mới tạo đúng một khách.
     * Khóa advisory theo (merchantId, SĐT chuẩn hóa) trong transaction
     * vì SELECT FOR UPDATE không khóa được dòng chưa tồn tại; hai quầy
     * cùng tạo một số mới chỉ tạo một khách, quầy sau nhận khách cũ.
     * Không thêm ràng buộc duy nhất mù lên dữ liệu cũ có thể trùng số.
     */
    @Override @Transactional
    public PosResolveResult resolveForPosDebt(String merchantId,String name,String phone){
        requireMerchant(merchantId);
        String n=normalizeName(name), p=normalizePhone(phone);
        if(em==null)
            throw new BusinessException("CUSTOMER_LOCK_UNAVAILABLE",HttpStatus.SERVICE_UNAVAILABLE);
        em.createNativeQuery("select pg_advisory_xact_lock(hashtextextended(?1, 0))")
            .setParameter(1,"posadvance:pos-customer-debt:"+merchantId+":"+p)
            .getSingleResult();
        var exact=repo.findByMerchantIdAndNormalizedNameAndNormalizedPhone(merchantId,n,p);
        if(exact.size()>1)
            throw new BusinessException("CUSTOMER_AMBIGUOUS_MATCH",HttpStatus.CONFLICT,
                "CUSTOMER_AMBIGUOUS_MATCH",
                Map.of("customerIds",exact.stream().map(c->c.getId().toString()).toList()));
        if(exact.size()==1){
            var c=exact.get(0);
            return new PosResolveResult(c.getId(),c.getName(),c.getPhone(),false);
        }
        var samePhone=repo.findByMerchantIdAndNormalizedPhone(merchantId,p);
        if(!samePhone.isEmpty())
            throw new BusinessException("POS_CUSTOMER_PHONE_EXISTS_DIFFERENT_NAME",
                HttpStatus.CONFLICT,"POS_CUSTOMER_PHONE_EXISTS_DIFFERENT_NAME",
                Map.of("savedName",samePhone.get(0).getName(),
                       "savedNames",samePhone.stream().map(CustomerProfile::getName).toList(),
                       "phone",p));
        var created=repo.saveAndFlush(new CustomerProfile(
            merchantId,name.trim().replaceAll("\\s+"," "),n,p,p));
        return new PosResolveResult(created.getId(),created.getName(),created.getPhone(),true);
    }
}
