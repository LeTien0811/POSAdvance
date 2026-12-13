package com.posadvance.platform.workflow.internal.web;

import com.posadvance.platform.workflow.internal.PendingApprovalException;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import org.springframework.core.annotation.Order;
import org.springframework.core.Ordered;
import java.util.Map;
@RestControllerAdvice @Order(Ordered.HIGHEST_PRECEDENCE)
class ApprovalResponseAdvice {
    @ExceptionHandler(PendingApprovalException.class) ResponseEntity<Map<String,String>> pending(PendingApprovalException ex) {
        return ResponseEntity.accepted().body(Map.of("requestId",ex.requestId(),"status",ex.status(),"code","APPROVAL_PENDING"));
    }
}
