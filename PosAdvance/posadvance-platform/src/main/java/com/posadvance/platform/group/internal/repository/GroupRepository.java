package com.posadvance.platform.group.internal.repository;

import com.posadvance.platform.group.internal.entity.Group;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GroupRepository extends JpaRepository<Group, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from BusinessGroup g where g.groupId = :id")
    Optional<Group> lockById(@Param("id") String groupId);
}
