package com.posadvance.platform.order.internal.servicequeue;
import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.finance.api.shift.OperationalShiftGate;
import java.time.*; import java.util.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
/** Hàng đợi dịch vụ (DEC-10): nhân viên chỉ thấy việc của mình/được giao;
 *  quản lý thấy phạm vi được ủy quyền kèm danh tính nhân viên. */
@Service
public class ServiceQueueService {
    private static final List<String> OPEN=List.of("QUEUED","IN_PROGRESS","RESCHEDULED","OVERDUE");
    private final ServiceTaskRepository tasks; private final ServiceTaskHandoverRepository handovers;

    @Autowired(required = false)
    private CurrentActorContextProvider actors;
    @Autowired(required = false)
    private AuthorizationApi authorization;
    @Autowired(required = false)
    private OperationalShiftGate operationalShifts;

    public ServiceQueueService(ServiceTaskRepository tasks,ServiceTaskHandoverRepository handovers){
        this.tasks=tasks;this.handovers=handovers;
    }

    private void guardUserAccess(String merchantId, String storeId, String... actions) {
        if (!(SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken jwt)
                || !jwt.isAuthenticated()) {
            return;
        }
        if (actors == null || authorization == null) {
            throw new BusinessException("SERVICE_QUEUE_AUTHORIZATION_UNAVAILABLE", HttpStatus.FORBIDDEN);
        }
        CurrentActorContext actor = actors.current();
        if (actor == null || !merchantId.equals(actor.merchantId())) {
            throw new BusinessException("SERVICE_QUEUE_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        }
        AuthorizationDecisionDto storeAccess = authorization.checkStoreAccess(actor.keycloakUserId(), storeId);
        if (storeAccess == null || !storeAccess.allowed()) {
            if (storeAccess != null && "OPERATIONAL_SHIFT_REQUIRED".equals(storeAccess.reason())) {
                throw new BusinessException("OPERATIONAL_SHIFT_REQUIRED", HttpStatus.FORBIDDEN);
            }
            throw new BusinessException("SERVICE_QUEUE_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        }
        AuthorizationDecisionDto last = null;
        for (String action : actions) {
            last = authorization.authorize(action, "STORE", storeId, merchantId, storeId);
            if (last != null && last.allowed()) {
                return;
            }
            if (last != null && "OPERATIONAL_SHIFT_REQUIRED".equals(last.reason())) {
                throw new BusinessException("OPERATIONAL_SHIFT_REQUIRED", HttpStatus.FORBIDDEN);
            }
        }
        throw new BusinessException("SERVICE_QUEUE_ACCESS_DENIED", HttpStatus.FORBIDDEN);
    }

    @Transactional public ServiceTask create(String merchantId,String storeId,UUID orderId,String createdBy,
            String assignedTo,LocalDate dueDate,Instant appointmentAt,String workTicketRef){
        // Hạn dịch vụ: trong ngày hoặc theo lịch hẹn; không có cả hai thì mặc định hôm nay.
        LocalDate due=dueDate!=null?dueDate:(appointmentAt!=null?null:LocalDate.now());
        return tasks.save(new ServiceTask(merchantId,storeId,orderId,createdBy,
            assignedTo!=null?assignedTo:createdBy,due,appointmentAt,workTicketRef));
    }
    @Transactional(readOnly=true)
    public List<ServiceTask> myQueue(String merchantId,String storeId,String memberId){
        guardUserAccess(merchantId, storeId, "POS_OPERATION", "ORDER_DIRECTORY");
        return tasks.findByMerchantIdAndStoreIdAndAssignedToAndStatusIn(merchantId,storeId,memberId,OPEN);
    }
    /** Chỉ gọi sau khi Authorization xác nhận quyền quản lý phạm vi Store. */
    @Transactional(readOnly=true)
    public List<ServiceTask> managerQueue(String merchantId,String storeId){
        guardUserAccess(merchantId, storeId, "ORDER_DIRECTORY", "CASH_SHIFT_MANAGEMENT");
        return tasks.findByMerchantIdAndStoreIdAndStatusIn(merchantId,storeId,OPEN);
    }
    @Transactional public ServiceTask handover(String merchantId,UUID taskId,String toMember,String reason,String by){
        if(reason==null||reason.isBlank())
            throw new BusinessException("HANDOVER_REASON_REQUIRED",HttpStatus.BAD_REQUEST);
        var t=tasks.findByIdAndMerchantId(taskId,merchantId)
            .orElseThrow(()->new BusinessException("SERVICE_TASK_NOT_FOUND",HttpStatus.NOT_FOUND));
        guardUserAccess(merchantId, t.getStoreId(), "ORDER_DIRECTORY", "CASH_SHIFT_MANAGEMENT");
        if (operationalShifts != null
                && SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken jwt
                && jwt.isAuthenticated()) {
            operationalShifts.fence(merchantId, t.getStoreId());
        }
        handovers.save(new ServiceTaskHandover(taskId,t.getAssignedTo(),toMember,reason,by));
        t.assign(toMember); return tasks.save(t);
    }
    @Transactional public ServiceTask complete(String merchantId,UUID taskId,String completedBy,String paymentBy){
        var t=tasks.findByIdAndMerchantId(taskId,merchantId)
            .orElseThrow(()->new BusinessException("SERVICE_TASK_NOT_FOUND",HttpStatus.NOT_FOUND));
        guardUserAccess(merchantId, t.getStoreId(), "POS_OPERATION", "ORDER_DIRECTORY");
        if (operationalShifts != null
                && SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken jwt
                && jwt.isAuthenticated()) {
            operationalShifts.fence(merchantId, t.getStoreId());
        }
        if(t.getStatus().equals("COMPLETED")||t.getStatus().equals("CANCELLED"))
            throw new BusinessException("SERVICE_TASK_TERMINAL",HttpStatus.CONFLICT);
        t.complete(completedBy,paymentBy); return tasks.save(t);
    }
    /** Cuối ngày: việc chưa xong quá hạn chuyển OVERDUE, không tự hoàn thành/hủy. */
    @Transactional public int markOverdue(String merchantId,String storeId,LocalDate today){
        int n=0;
        for(var t: managerQueue(merchantId,storeId)){
            if(t.getDueDate()!=null&&t.getDueDate().isBefore(today)&&!t.getStatus().equals("OVERDUE")){
                t.setStatus("OVERDUE"); tasks.save(t); n++;
            }
        }
        return n;
    }
}
