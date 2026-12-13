package com.posadvance.platform.order.internal.servicequeue;
import jakarta.persistence.*; import java.time.*; import java.util.UUID;
/** Việc dịch vụ trong hàng đợi (DEC-10): createdBy bất biến, bàn giao có lý do/lịch sử,
 *  người hoàn thành/thu tiền thực tế tách riêng. */
@Entity @Table(name="service_tasks",schema="order_schema")
public class ServiceTask {
    @Id private UUID id;
    @Column(name="merchant_id",nullable=false,updatable=false) private String merchantId;
    @Column(name="store_id",nullable=false,updatable=false) private String storeId;
    @Column(name="order_id",updatable=false) private UUID orderId;
    @Column(name="created_by",nullable=false,updatable=false) private String createdBy;
    @Column(name="assigned_to") private String assignedTo;
    @Column(name="completed_by") private String completedBy;
    @Column(name="payment_collected_by") private String paymentCollectedBy;
    @Column(nullable=false) private String status="QUEUED";
    @Column(name="due_date") private LocalDate dueDate;
    @Column(name="appointment_at") private Instant appointmentAt;
    @Column(name="work_ticket_ref") private String workTicketRef;
    @Column(name="created_at",nullable=false,updatable=false) private Instant createdAt;
    protected ServiceTask() {}
    public ServiceTask(String merchantId,String storeId,UUID orderId,String createdBy,String assignedTo,
                       LocalDate dueDate,Instant appointmentAt,String workTicketRef){
        this.id=UUID.randomUUID();this.merchantId=merchantId;this.storeId=storeId;this.orderId=orderId;
        this.createdBy=createdBy;this.assignedTo=assignedTo;this.dueDate=dueDate;
        this.appointmentAt=appointmentAt;this.workTicketRef=workTicketRef;this.createdAt=Instant.now();
    }
    public UUID getId(){return id;} public String getMerchantId(){return merchantId;}
    public String getStoreId(){return storeId;} public String getCreatedBy(){return createdBy;}
    public String getAssignedTo(){return assignedTo;} public String getStatus(){return status;}
    public LocalDate getDueDate(){return dueDate;}
    void assign(String to){assignedTo=to;}
    void setStatus(String s){status=s;}
    void complete(String by,String paymentBy){status="COMPLETED";completedBy=by;paymentCollectedBy=paymentBy;}
    void reschedule(LocalDate d,Instant at){status="RESCHEDULED";dueDate=d;appointmentAt=at;}
}
