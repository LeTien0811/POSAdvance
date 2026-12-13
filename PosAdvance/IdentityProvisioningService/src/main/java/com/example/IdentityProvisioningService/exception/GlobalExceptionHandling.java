package com.example.IdentityProvisioningService.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.example.IdentityProvisioningService.dto.ErrorResponse;

import io.jsonwebtoken.ExpiredJwtException;
import lombok.extern.slf4j.Slf4j;

@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandling {
    // 1. Xử lý lỗi đặc thù (Ví dụ: Lỗi token)
    @ExceptionHandler(ExpiredJwtException.class)
    public ResponseEntity<ErrorResponse> handleJwtException(ExpiredJwtException ex) {
        ErrorResponse error = new ErrorResponse("AUTH_001", "Thời gian đăng nhập đã hết hạn vui lòng đăng nhập lại",
                System.currentTimeMillis());
        return new ResponseEntity<ErrorResponse>(error, HttpStatus.UNAUTHORIZED);
    }

    // Xử lý lỗi Rate Limit (Vượt quá số lượng request cho phép)
    @ExceptionHandler(RateLimitException.class)
    public ResponseEntity<ErrorResponse> handleRateLimitException(RateLimitException ex) {
        log.warn("Rate limit vi phạm: {}", ex.getMessage());
        return buildResponse(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMIT_EXCEEDED", ex.getMessage());
    }

    // 2. Xử lý lỗi Validate dữ liệu (Ví dụ: Dữ liệu đầu vào sai format)
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidationException(MethodArgumentNotValidException ex) {
        String message = ex.getBindingResult().getFieldErrors().get(0).getDefaultMessage();
        return buildResponse(HttpStatus.BAD_REQUEST, "VAL_001", message);
    }

    // 3. Xử lý lỗi logic nghiệp vụ được ném cố ý (Ví dụ: Sai mật khẩu, trùng email)
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ErrorResponse> handleBusinessException(BusinessException ex) {
        log.warn("Yêu cầu không hợp lệ (Business Logic): {}", ex.getMessage());
        return buildResponse(HttpStatus.BAD_REQUEST, "BAD_REQ_001", ex.getMessage());
    }

    // 4. Xử lý lỗi tham số kỹ thuật (Ví dụ: Lỗi parse cookie, lỗi định dạng tham số
    // nội bộ)
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponse> handleIllegalArgumentException(IllegalArgumentException ex) {
        log.error("Lỗi dữ liệu hệ thống (IllegalArgumentException): ", ex);
        return buildResponse(HttpStatus.BAD_REQUEST, "SYS_400",
                "Dữ liệu không hợp lệ hoặc lỗi hệ thống. Vui lòng thử lại sau.");
    }

    // 4. Xử lý "vét cạn" (Catch-all) - Tất cả lỗi khác không được định nghĩa ở trên
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGeneralException(Exception ex) {
        log.error("Internal Server Error: ", ex); // Quan trọng: Phải log lỗi để dev check
        return buildResponse(HttpStatus.INTERNAL_SERVER_ERROR, "SYS_500", "Hệ thống đang bận thử lại sau");
    }

    private ResponseEntity<ErrorResponse> buildResponse(HttpStatus status, String code, String message) {
        ErrorResponse error = new ErrorResponse(code, message, System.currentTimeMillis());
        return new ResponseEntity<ErrorResponse>(error, status);
    }
}
