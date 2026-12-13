package com.posadvance.platform.order.internal.servicequeue;
import jakarta.persistence.*; import java.time.Instant; import java.util.UUID;
/** Lịch sử bàn giao việc — lý do bắt buộc, bất biến sau khi ghi. */
@Entity @Table(name="service_task_handovers",schema="order_schema")
public class ServiceTaskHandover {
    @Id private UUID id;
    @Column(name="task_id",nullable=false,updatable=false) private UUID taskId;
    @Column(name="from_member",updatable=false) private String fromMember;
    @Column(name="to_member",nullable=false,updatable=false) private String toMember;
    @Column(nullable=false,updatable=false) private String reason;
    @Column(name="handed_over_by",nullable=false,updatable=false) private String handedOverBy;
    @Column(name="created_at",nullable=false,updatable=false) private Instant createdAt;
    protected ServiceTaskHandover() {}
    public ServiceTaskHandover(UUID taskId,String from,String to,String reason,String by){
        this.id=UUID.randomUUID();this.taskId=taskId;this.fromMember=from;this.toMember=to;
        this.reason=reason;this.handedOverBy=by;this.createdAt=Instant.now();
    }
}
