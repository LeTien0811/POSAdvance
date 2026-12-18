package com.posadvance.platform.common.exception;

import com.posadvance.platform.common.dto.ErrorResponse;
import io.jsonwebtoken.ExpiredJwtException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.HashMap;
import java.util.Map;

@RestControllerAdvice
@Order(Ordered.LOWEST_PRECEDENCE)
@Slf4j
public class GlobalExceptionHandler {

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ErrorResponse> handleAuthenticationException(AuthenticationException ex) {
        return buildResponse(HttpStatus.UNAUTHORIZED, "AUTH_001", "Vui lòng đăng nhập lại");
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDeniedException(AccessDeniedException ex) {
        return buildResponse(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "Bạn không có quyền thực hiện thao tác này");
    }

    @ExceptionHandler({ HttpMessageNotReadableException.class, ServletRequestBindingException.class,
            MethodArgumentTypeMismatchException.class })
    public ResponseEntity<ErrorResponse> handleRequestBindingException(Exception ex) {
        // Do not expose rejected JSON, identifiers, headers or parser details in the
        // response.
        log.warn(
                "Request binding failed [{}]",
                ex.getClass().getSimpleName(),
                ex);

        return buildResponse(HttpStatus.BAD_REQUEST, "SYS_400", "Dữ liệu yêu cầu không hợp lệ");
    }

    @ExceptionHandler({ HttpRequestMethodNotSupportedException.class, HttpMediaTypeNotSupportedException.class })
    public ResponseEntity<ErrorResponse> handleUnsupportedHttpRequest(Exception ex) {
        var contract = (org.springframework.web.ErrorResponse) ex;
        return ResponseEntity.status(contract.getStatusCode()).headers(contract.getHeaders())
                .body(new ErrorResponse("SYS_" + contract.getStatusCode().value(),
                        "Phương thức hoặc định dạng yêu cầu không được hỗ trợ", System.currentTimeMillis()));
    }

    @ExceptionHandler(ExpiredJwtException.class)
    public ResponseEntity<ErrorResponse> handleJwtException(ExpiredJwtException ex) {
        ErrorResponse error = new ErrorResponse("AUTH_001", "Thời gian đăng nhập đã hết hạn vui lòng đăng nhập lại",
                System.currentTimeMillis());
        return new ResponseEntity<>(error, HttpStatus.UNAUTHORIZED);
    }

    @ExceptionHandler(RateLimitException.class)
    public ResponseEntity<ErrorResponse> handleRateLimitException(RateLimitException ex) {
        log.warn("Rate limit vi phạm: {}", ex.getMessage());
        return buildResponse(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMIT_EXCEEDED", ex.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidationException(MethodArgumentNotValidException ex) {
        Map<String, String> errors = new HashMap<>();
        ex.getBindingResult().getAllErrors().forEach(error -> {
            String fieldName = error instanceof FieldError
                    ? ((FieldError) error).getField()
                    : error.getObjectName();
            String errorMessage = error.getDefaultMessage();
            errors.put(fieldName, errorMessage);
        });

        ErrorResponse errorResp = ErrorResponse.builder()
                .status("VAL_001")
                .message("Dữ liệu đầu vào không hợp lệ")
                .timeStamp(System.currentTimeMillis())
                .details(errors)
                .build();

        return new ResponseEntity<>(errorResp, HttpStatus.UNPROCESSABLE_CONTENT);
    }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<ErrorResponse> handleDatabaseException(DataAccessException ex) {
        log.error("Lỗi Database: ", ex);
        if (ex instanceof DataIntegrityViolationException) {
            ErrorResponse error = new ErrorResponse("DB_409", "Dữ liệu đã tồn tại hoặc vi phạm ràng buộc hệ thống.",
                    System.currentTimeMillis());
            return new ResponseEntity<>(error, HttpStatus.CONFLICT);
        }

        ErrorResponse error = new ErrorResponse("DB_500", "Lỗi xử lý dữ liệu hệ thống.", System.currentTimeMillis());
        return new ResponseEntity<>(error, HttpStatus.INTERNAL_SERVER_ERROR);
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ErrorResponse> handleBusinessException(BusinessException ex) {
        log.warn("Yêu cầu không hợp lệ (Business Logic): {}", ex.getMessage());
        ErrorResponse error = new ErrorResponse(
                ex.getErrorCode() != null ? ex.getErrorCode() : "BAD_REQ_001", ex.getMessage(),
                System.currentTimeMillis());
        error.setDetails(ex.getDetails());
        return new ResponseEntity<>(error, ex.getStatus());
    }

    @ExceptionHandler(OrderCancellationStockEvidenceMissingException.class)
    public ResponseEntity<ErrorResponse> handleOrderCancellationStockEvidenceMissing(
            OrderCancellationStockEvidenceMissingException ex) {
        log.warn("Yêu cầu hủy đơn bị từ chối do thiếu bằng chứng dòng hàng: {}", ex.getMessage());
        return buildResponse(HttpStatus.CONFLICT, OrderCancellationStockEvidenceMissingException.ERROR_CODE,
                ex.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponse> handleIllegalArgumentException(IllegalArgumentException ex) {
        log.error("Lỗi dữ liệu hệ thống (IllegalArgumentException): ", ex);
        return buildResponse(HttpStatus.BAD_REQUEST, "SYS_400",
                "Dữ liệu không hợp lệ hoặc lỗi hệ thống. Vui lòng thử lại sau.");
    }

    @ExceptionHandler(org.springframework.web.context.request.async.AsyncRequestNotUsableException.class)
    public void handleDisconnectedResponse(
            org.springframework.web.context.request.async.AsyncRequestNotUsableException ex,
            jakarta.servlet.http.HttpServletResponse response) {
        // A closed SSE/client response cannot receive a JSON error body.
        log.debug("Client disconnected from asynchronous response");
    }

    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNoResourceFoundException(
            org.springframework.web.servlet.resource.NoResourceFoundException ex) {
        log.debug("Endpoint or static resource not found: {}", ex.getResourcePath());
        return buildResponse(HttpStatus.NOT_FOUND, "SYS_404", "Không tìm thấy tài nguyên hoặc đường dẫn yêu cầu");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGeneralException(Exception ex) {
        log.error("Internal Server Error: ", ex);
        return buildResponse(HttpStatus.INTERNAL_SERVER_ERROR, "SYS_500", "Hệ thống đang bận thử lại sau");
    }

    private ResponseEntity<ErrorResponse> buildResponse(HttpStatus status, String code, String message) {
        ErrorResponse error = new ErrorResponse(code, message, System.currentTimeMillis());
        return new ResponseEntity<>(error, status);
    }
}
