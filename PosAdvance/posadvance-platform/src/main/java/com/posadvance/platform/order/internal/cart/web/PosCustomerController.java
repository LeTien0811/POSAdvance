package com.posadvance.platform.order.internal.cart.web;

import com.posadvance.platform.customer.api.CustomerApi;
import com.posadvance.platform.order.internal.cart.PosCustomerService;
import lombok.RequiredArgsConstructor;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Khach ghi no tai quay POS: tim chi doc (6B-1-BE), tra cuu ten + SDT
 * va tao/gan khach khi bam ghi no (6B-1C-BE), quyen POS_OPERATION tai
 * Diem. Dung POST cho tra cuu de ten/SDT khong nam trong dia chi goi.
 */
@RestController
@RequestMapping("/api/v1/pos/customers")
@RequiredArgsConstructor
class PosCustomerController {

    private final PosCustomerService service;

    @GetMapping
    CustomerApi.SearchPage search(
            @RequestParam String storeId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.search(storeId, keyword, page, size);
    }

    /** Yêu cầu tra cứu/tạo khách ghi nợ; Chuỗi lấy từ actor đã xác minh. */
    record PosCustomerRequest(
            @NotBlank @Size(max = 64) String storeId,
            @NotBlank @Size(max = 200) String name,
            @NotBlank @Size(max = 32) String phone) {}

    @PostMapping("/lookup")
    CustomerApi.PosLookupResult lookup(@Valid @RequestBody PosCustomerRequest request) {
        return service.lookup(request.storeId(), request.name(), request.phone());
    }

    @PostMapping("/resolve-for-debt")
    CustomerApi.PosResolveResult resolveForDebt(@Valid @RequestBody PosCustomerRequest request) {
        return service.resolveForDebt(request.storeId(), request.name(), request.phone());
    }
}
