package com.example.GateWayFintech.session;

/**
 * Nhận diện lỗi hash session zombie của Spring Session Redis
 * (thiếu creationTime hoặc sai kiểu khi map). Chỉ dùng để phân
 * loại/log, không log session id/token.
 */
final class CorruptSessionErrors {

    private CorruptSessionErrors() {
    }

    static boolean isCorrupt(Throwable ex) {
        for (Throwable current = ex; current != null; current = current.getCause()) {
            if (current instanceof ClassCastException) {
                return true;
            }
            if (current instanceof IllegalStateException
                    && current.getMessage() != null
                    && current.getMessage().contains("creationTime")) {
                return true;
            }
            if (current.getCause() == current) {
                break;
            }
        }
        return false;
    }
}
