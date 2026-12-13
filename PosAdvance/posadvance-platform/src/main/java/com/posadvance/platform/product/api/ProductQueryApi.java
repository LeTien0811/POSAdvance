package com.posadvance.platform.product.api;

import com.posadvance.platform.product.api.dto.ProductSummaryResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface ProductQueryApi {

    Page<ProductSummaryResponse> search(String keyword, String status, Pageable pageable);

    ProductSummaryResponse detail(String productId);
}
