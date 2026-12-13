package com.posadvance.platform.group.api;

import java.util.Optional;
import java.util.Collection;
import java.util.List;

/** Caller chịu trách nhiệm xác minh quyền và quan hệ sở hữu Group. */
public interface GroupQueryApi {
    Optional<GroupSummary> findById(String groupId);

    /** Không tự cấp quyền: caller phải lọc phạm vi được phép trước khi gọi. */
    List<GroupSummary> findByIds(Collection<String> groupIds);

    /** Chỉ dùng trong transaction ghi sau khi caller kiểm tra quyền. */
    GroupSummary lockById(String groupId);
}
