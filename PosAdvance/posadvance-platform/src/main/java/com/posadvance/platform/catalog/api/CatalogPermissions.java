package com.posadvance.platform.catalog.api;

/**
 * Compile-time permission codes already used by Price/Inventory call sites.
 *
 * <p>These constants do not grant permission and do not prove that a seed or
 * Role grant exists. Most values match the frontend authorization SSOT;
 * INVENTORY_ADJUST, INVENTORY_COST_VIEW and PRICING_SYSTEM_UPDATE were found
 * only at backend call sites and still require seed/SSOT confirmation.
 * Authorization remains fail-closed when no grant exists.</p>
 */
public final class CatalogPermissions {
    public static final String BULK_PRICE_MANAGEMENT = "BULK_PRICE_MANAGEMENT";
    public static final String INVENTORY_ADJUST = "INVENTORY_ADJUST";
    public static final String INVENTORY_COST_VIEW = "INVENTORY_COST_VIEW";
    public static final String INVENTORY_LOT_MANAGEMENT = "INVENTORY_LOT_MANAGEMENT";
    public static final String INVENTORY_MOVEMENT_HISTORY = "INVENTORY_MOVEMENT_HISTORY";
    public static final String INVENTORY_OVERVIEW = "INVENTORY_OVERVIEW";
    public static final String INVENTORY_REPORT = "INVENTORY_REPORT";
    public static final String PRICE_CATALOG = "PRICE_CATALOG";
    public static final String PRICE_MANAGEMENT = "PRICE_MANAGEMENT";
    public static final String PRICE_SCHEDULING = "PRICE_SCHEDULING";
    public static final String PRICING_MANAGE = "PRICING_MANAGE";
    public static final String PRICING_READ = "PRICING_READ";
    public static final String PRICING_SYSTEM_UPDATE = "PRICING_SYSTEM_UPDATE";
    public static final String PROMOTION_CATALOG = "PROMOTION_CATALOG";
    public static final String PROMOTION_MANAGEMENT = "PROMOTION_MANAGEMENT";
    // Đợt 5 Commit 1 (V5_147): cặp chuẩn song song legacy PROMOTION_*.
    public static final String PROMOTION_MANAGE = "PROMOTION_MANAGE";
    public static final String PROMOTION_READ = "PROMOTION_READ";
    // Legacy PROMOTION_* seed V5_112, chạy song song qua UAT Đợt 5.
    public static final String PROMOTION_CREATE = "PROMOTION_CREATE";
    public static final String PROMOTION_UPDATE = "PROMOTION_UPDATE";
    public static final String PROMOTION_DELETE = "PROMOTION_DELETE";
    public static final String STOCKTAKE_MANAGEMENT = "STOCKTAKE_MANAGEMENT";
    public static final String STOCK_DOCUMENT_HISTORY = "STOCK_DOCUMENT_HISTORY";
    public static final String STOCK_ISSUE_MANAGEMENT = "STOCK_ISSUE_MANAGEMENT";
    public static final String STOCK_RECEIPT_MANAGEMENT = "STOCK_RECEIPT_MANAGEMENT";
    public static final String STOCK_TRANSFER_DISPATCH = "STOCK_TRANSFER_DISPATCH";
    public static final String STOCK_TRANSFER_MANAGEMENT = "STOCK_TRANSFER_MANAGEMENT";
    public static final String STOCK_TRANSFER_RECEIVING = "STOCK_TRANSFER_RECEIVING";
    public static final String STOCK_TRANSFER_REVERSAL = "STOCK_TRANSFER_REVERSAL";

    private CatalogPermissions() {
    }
}
