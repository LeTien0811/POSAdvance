package com.posadvance.platform.workflow.internal.persistence;
import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;
@Entity @Table(name="workflow_dispatch",schema="workflow_schema") @Getter @Setter @NoArgsConstructor
public class WorkflowDispatch {
    @Id private String deliveryId;
    @Column(nullable=false,updatable=false) private String requestId;
    @Column(nullable=false,updatable=false) private String kind;
    @Column(nullable=false) private String status;
    private String leaseToken;private Instant leaseUntil;private Instant nextAttempt;private int attempts;
    @Column(nullable=false,updatable=false) private Instant createdAt;
    @Version private Long version;
}
