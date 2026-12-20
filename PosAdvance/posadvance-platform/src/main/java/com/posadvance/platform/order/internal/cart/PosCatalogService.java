package com.posadvance.platform.order.internal.cart;

import com.posadvance.platform.inventory.api.InventoryHoldApi;
import com.posadvance.platform.order.api.pos.PosCatalogContracts.Category;
import com.posadvance.platform.order.api.pos.PosCatalogContracts.Item;
import com.posadvance.platform.order.api.pos.PosCatalogContracts.Page;
import com.posadvance.platform.order.api.pos.PosCatalogContracts.ScanResult;
import com.posadvance.platform.order.api.pos.PosCatalogContracts.UnitOption;
import com.posadvance.platform.product.api.ProductCatalogQueryApi;
import com.posadvance.platform.product.api.ProductCatalogQueryApi.PosSellableView;
import com.posadvance.platform.product.api.ProductCatalogQueryApi.ProductSummaryView;
import com.posadvance.platform.product.api.ProductCatalogQueryApi.ProductUomLine;
import com.posadvance.platform.product.api.ProductCatalogQueryApi.StoreCatalogQuery;
import com.posadvance.platform.product.api.ProductCatalogQueryApi.StoreSellableItem;
import com.posadvance.platform.product.api.ProductCatalogQueryApi.UnitPriceView;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * POS catalog/lookup Backend (Đợt 6, 6A-3).
 *
 * <p>Quyền + tenant qua {@link CartAccess} (POS_OPERATION tại đúng
 * Điểm Kinh Doanh, fence nguồn quyền); Chuỗi Kinh Doanh lấy từ actor
 * đã xác minh, không nhận từ client. Danh mục/giá theo đơn vị lấy từ
 * {@link ProductCatalogQueryApi} của module Product (đã lọc
 * selling_enabled + pos_visible trước phân trang, giá bốn tầng đúng
 * đơn vị), tồn khả dụng theo đơn vị lấy một lượt batch từ
 * {@link InventoryHoldApi#availabilityByUnit}. Sản phẩm thuộc danh
 * mục đã ngưng không hiện trên lưới POS và quét mã trả lý do rõ
 * ràng thay vì cho thêm giỏ.</p>
 */
@Service
@RequiredArgsConstructor
@Transactional(rollbackFor = Exception.class)
public class PosCatalogService {

    private final CartAccess access;
    private final ProductCatalogQueryApi catalog;
    private final InventoryHoldApi inventory;

    public Page search(String storeId, String keyword, String categoryId, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw CartAccess.error("POS_CATALOG_INVALID_PAGE", HttpStatus.BAD_REQUEST);
        }
        return access.store(storeId, (actor, store) -> {
            var result = catalog.searchStoreSellableCatalog(new StoreCatalogQuery(
                    actor.merchantId(), store, keyword, categoryId, page, size));
            // Danh mục ngưng đã bị lọc TRƯỚC phân trang ở tầng query
            // Product (6B-1-BE) nên totalElements/trang khớp nội dung;
            // không lọc lại sau phân trang ở đây.
            List<StoreSellableItem> sellable = result.content().stream()
                    .filter(item -> item.product() != null)
                    .toList();
            Map<String, InventoryHoldApi.UnitAvailability> stock =
                    availability(actor.merchantId(), store, sellable);
            List<Item> items = sellable.stream()
                    .map(item -> toItem(item, stock)).toList();
            return new Page(items, result.totalElements(), result.page(), result.size());
        });
    }

    /** Danh mục lọc POS dưới POS_OPERATION tại đúng Điểm (6B-1-BE). */
    public List<Category> categories(String storeId) {
        return access.store(storeId, (actor, store) ->
                catalog.listStorePosCategories(actor.merchantId(), store).stream()
                        .map(c -> new Category(c.categoryId(), c.code(), c.name(),
                                c.sortOrder(), c.productCount()))
                        .toList());
    }

    public ScanResult scan(String storeId, String code) {
        if (code == null || code.isBlank() || code.length() > 255) {
            throw CartAccess.error("POS_SCAN_INVALID_CODE", HttpStatus.BAD_REQUEST);
        }
        return access.store(storeId, (actor, store) -> {
            PosSellableView view = catalog.findPosSellableByScanCode(
                    actor.merchantId(), store, code.trim())
                    .orElseThrow(() -> CartAccess.error(
                            "POS_SCAN_NOT_FOUND", HttpStatus.NOT_FOUND));
            // Lấy đủ đơn vị + giá từng đơn vị qua catalog Điểm theo
            // productId; sản phẩm bị tắt bán/ẩn POS không có trong
            // catalog nên dựng item tối thiểu từ kết quả quét để báo
            // lý do thay vì cho thêm giỏ.
            Item item = catalog.findStoreSellableItem(
                    actor.merchantId(), store, view.product().productId())
                    .map(candidate -> toItem(candidate, availability(
                            actor.merchantId(), store, List.of(candidate))))
                    .orElseGet(() -> scannedItem(actor.merchantId(), store, view));
            String reason = sellableReason(view);
            return new ScanResult(item, view.scannedUomCode(),
                    view.sellingEnabled(), view.posVisible(),
                    reason == null, reason);
        });
    }

    private Item scannedItem(String merchantId, String storeId, PosSellableView view) {
        ProductSummaryView product = view.product();
        var stock = inventory.availabilityByUnit(merchantId, storeId,
                List.of(new InventoryHoldApi.UnitKey(
                        product.productId(), view.scannedUomCode())));
        InventoryHoldApi.UnitAvailability availability =
                stock.isEmpty() ? null : stock.get(0);
        UnitOption unit = new UnitOption(
                view.scannedUomCode(), null, null, view.barcode(),
                view.baseUnit(), view.baseUnit(), view.conversionFactor(),
                view.priceConfigured(), view.priceStatus(), view.effectivePrice(),
                view.currencyCode(), view.priceTier(),
                availability == null ? null : availability.availableBase(),
                availability == null ? null : availability.sellableQuantity(),
                stockStatus(product.trackInventory(), availability));
        return new Item(product.productId(), product.name(), product.sku(),
                product.imageUrl(), product.categoryId(),
                product.category() == null ? null : product.category().name(),
                product.productKind(), product.trackInventory(),
                view.scannedUomCode(), List.of(unit));
    }

    private Map<String, InventoryHoldApi.UnitAvailability> availability(
            String merchantId, String storeId, List<StoreSellableItem> items) {
        List<InventoryHoldApi.UnitKey> keys = new ArrayList<>();
        for (StoreSellableItem item : items) {
            for (ProductUomLine line : item.uomLines()) {
                keys.add(new InventoryHoldApi.UnitKey(
                        item.product().productId(), line.uomCode()));
            }
        }
        Map<String, InventoryHoldApi.UnitAvailability> result = new LinkedHashMap<>();
        if (keys.isEmpty()) {
            return result;
        }
        // availabilityByUnit gioi han 100 khoa/lan: chia lo de trang
        // nhieu san pham x nhieu don vi khong sap catalog.
        for (int from = 0; from < keys.size(); from += 100) {
            var chunk = keys.subList(from, Math.min(from + 100, keys.size()));
            for (var entry : inventory.availabilityByUnit(merchantId, storeId, chunk)) {
                result.put(entry.productId() + "\n" + entry.unitCode(), entry);
            }
        }
        return result;
    }

    private Item toItem(StoreSellableItem item,
            Map<String, InventoryHoldApi.UnitAvailability> stock) {
        ProductSummaryView product = item.product();
        Map<String, UnitPriceView> prices = new LinkedHashMap<>();
        for (UnitPriceView price : item.unitPrices()) {
            prices.put(price.uomCode(), price);
        }
        List<UnitOption> units = new ArrayList<>();
        String defaultUnit = null;
        for (ProductUomLine line : item.uomLines()) {
            UnitPriceView price = prices.get(line.uomCode());
            boolean configured = price != null && price.priceConfigured();
            var availability = stock.get(product.productId() + "\n" + line.uomCode());
            if (line.defaultSelling()) {
                defaultUnit = line.uomCode();
            }
            units.add(new UnitOption(
                    line.uomCode(), line.displayName(), line.symbol(), line.barcode(),
                    line.base(), line.defaultSelling(), line.conversionFactor(),
                    configured,
                    configured ? "CONFIGURED" : "PRICE_NOT_CONFIGURED",
                    configured ? price.effectivePrice() : null,
                    price == null ? null : price.currencyCode(),
                    price == null ? null : price.priceTier(),
                    availability == null ? null : availability.availableBase(),
                    availability == null ? null : availability.sellableQuantity(),
                    stockStatus(product.trackInventory(), availability)));
        }
        if (defaultUnit == null) {
            defaultUnit = product.baseUomCode();
        }
        return new Item(product.productId(), product.name(), product.sku(),
                product.imageUrl(), product.categoryId(),
                product.category() == null ? null : product.category().name(),
                product.productKind(), product.trackInventory(),
                defaultUnit, units);
    }

    private static boolean categoryActive(ProductSummaryView product) {
        return product.categoryId() == null
                || (product.category() != null
                        && "ACTIVE".equals(product.category().status()));
    }

    private static String sellableReason(PosSellableView view) {
        if (!"ACTIVE".equals(view.product().status())) {
            return "PRODUCT_INACTIVE";
        }
        if (!categoryActive(view.product())) {
            return "CATEGORY_INACTIVE";
        }
        if (!view.sellingEnabled()) {
            return "STORE_NOT_SELLING";
        }
        if (!view.posVisible()) {
            return "POS_HIDDEN";
        }
        if (!view.effectiveSellable()) {
            return "PRODUCT_NOT_SELLABLE";
        }
        return null;
    }

    private static String stockStatus(boolean trackInventory,
            InventoryHoldApi.UnitAvailability availability) {
        if (!trackInventory || availability == null
                || availability.sellableQuantity() == null) {
            return "UNTRACKED";
        }
        return availability.sellableQuantity().compareTo(BigDecimal.ZERO) > 0
                ? "IN_STOCK" : "OUT_OF_STOCK";
    }
}
