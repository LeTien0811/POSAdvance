package com.posadvance.platform.workflow.internal.persistence;
import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;
@Entity @Table(name="workflow_inbox",schema="workflow_schema") @Getter @Setter @NoArgsConstructor @org.hibernate.annotations.Immutable
public class WorkflowInbox {
    @Id private String messageId;
    @Column(nullable=false,updatable=false) private String requestId;
    @Column(nullable=false,updatable=false) private String payloadHash;
    @Column(nullable=false,updatable=false) private Instant receivedAt;
}
