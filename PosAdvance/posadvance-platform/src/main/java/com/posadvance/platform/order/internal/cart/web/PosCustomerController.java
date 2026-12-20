package com.posadvance.platform.order.internal.cart.web;

import com.posadvance.platform.customer.api.CustomerApi;
import com.posadvance.platform.order.internal.cart.PosCustomerService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Tim khach hien huu chi doc cho POS (6B-1-BE): ten/SDT mot phan,
 * phan trang server-side, quyen POS_OPERATION tai Diem. Khong co
 * duong tao khach o day; tao/sua khach van qua API khach hang quan
 * tri rieng.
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
}
