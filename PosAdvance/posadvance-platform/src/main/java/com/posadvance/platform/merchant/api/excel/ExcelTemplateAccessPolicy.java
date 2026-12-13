package com.posadvance.platform.merchant.api.excel;
import com.posadvance.platform.common.context.CurrentActorContext;
/** Consumer-owned authorization port. Merchant must not depend back on Authorization. */
public interface ExcelTemplateAccessPolicy {
    void requireStoreRead(CurrentActorContext actor,String storeId,boolean financial);
}
