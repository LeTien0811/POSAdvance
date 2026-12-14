package com.posadvance.platform.common.web;

import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.common.dto.PageResponse;
import org.springframework.core.MethodParameter;
import org.springframework.data.domain.Page;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/**
 * Chuyển đổi an toàn các phản hồi HTTP chứa Spring Data Page/PageImpl sang PageResponse ổn định
 * trước bước Jackson serialization (BUG-005).
 * Hỗ trợ cả hai dạng trả về hiện hành: Page<T> trực tiếp và ApiResponse<Page<T>> mà không đổi
 * contract JSON phẳng phía Frontend hay bật VIA_DTO toàn cục gây gãy consumer.
 */
@RestControllerAdvice
public class StablePageResponseAdvice implements ResponseBodyAdvice<Object> {

    @Override
    public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
        return true;
    }

    @Override
    public Object beforeBodyWrite(
            Object body,
            MethodParameter returnType,
            MediaType selectedContentType,
            Class<? extends HttpMessageConverter<?>> selectedConverterType,
            ServerHttpRequest request,
            ServerHttpResponse response) {
        if (body instanceof Page<?> page) {
            return PageResponse.from(page);
        }
        if (body instanceof ApiResponse<?> api && api.getData() instanceof Page<?> page) {
            return ApiResponse.builder()
                    .success(api.isSuccess())
                    .message(api.getMessage())
                    .data(PageResponse.from(page))
                    .errorCode(api.getErrorCode())
                    .build();
        }
        return body;
    }
}
