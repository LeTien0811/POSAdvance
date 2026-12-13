package com.posadvance.platform.product.api;

import com.posadvance.platform.product.api.dto.CreateProductRequest;
import com.posadvance.platform.product.api.dto.ProductSummaryResponse;
import com.posadvance.platform.product.api.dto.UpdateProductRequest;

public interface ProductWriteApi {

    ProductSummaryResponse createProduct(CreateProductRequest request);

    ProductSummaryResponse updateProduct(String productId, UpdateProductRequest request);

    void inActiveProduct(String productId);

    void activeProduct(String productId);
}
