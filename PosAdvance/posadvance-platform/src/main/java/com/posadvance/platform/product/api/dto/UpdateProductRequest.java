package com.posadvance.platform.product.api.dto;

public record UpdateProductRequest(
                String name,
                String description,
                String sku,
                String barcode,
                String unitCode,
                String status) {
}
