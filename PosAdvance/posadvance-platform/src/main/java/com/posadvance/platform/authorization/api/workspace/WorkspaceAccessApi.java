package com.posadvance.platform.authorization.api.workspace;

import com.posadvance.platform.common.context.CurrentActorContext;
import java.util.List;

/**
 * Kiểm tra phạm vi làm việc; quyền ghi vẫn được khóa và kiểm tra trong
 * transaction.
 */
public interface WorkspaceAccessApi {
    void requireMerchant(CurrentActorContext actor, String merchantId, boolean write);

    boolean canViewStore(CurrentActorContext actor, String storeId);

    List<String> visibleStoreIds(CurrentActorContext actor);

    CurrentActorContext lockWrite(String action, String merchantId, String memberId, String storeId);
}
