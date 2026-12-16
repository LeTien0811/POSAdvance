package com.posadvance.platform.product.internal.web;

import com.posadvance.platform.product.api.ProductType;
import java.util.Arrays;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Catalog cố định Product Type cho form tạo/sửa sản phẩm. */
@RestController
@RequestMapping("/api/v1/products/product-types")
public class ProductTypeCatalogController {
    public record ProductTypeView(String code, String labelVi) {}
    @GetMapping
    public List<ProductTypeView> list() {
        return Arrays.stream(ProductType.values())
                .map(t -> new ProductTypeView(t.name(), t.labelVi())).toList();
    }
}
