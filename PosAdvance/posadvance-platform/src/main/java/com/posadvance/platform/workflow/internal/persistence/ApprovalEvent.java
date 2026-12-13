package com.posadvance.platform.workflow.internal.persistence;
import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;
@Entity @Table(name="approval_events",schema="workflow_schema") @Getter @Setter @NoArgsConstructor @org.hibernate.annotations.Immutable
public class ApprovalEvent {
    @Id private String eventId;
    @Column(nullable=false,updatable=false) private String requestId;
    @Column(nullable=false,updatable=false) private String eventType;
    @Column(nullable=false,updatable=false) private String actorUserId;
    @Column(nullable=false,updatable=false) private String actorMembershipId;
    @Column(nullable=false,updatable=false,columnDefinition="text") private String evidence;
    @Column(nullable=false,updatable=false) private Instant occurredAt;
}
