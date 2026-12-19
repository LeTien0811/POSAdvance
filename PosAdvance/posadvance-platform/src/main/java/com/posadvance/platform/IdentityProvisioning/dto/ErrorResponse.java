package com.posadvance.platform.IdentityProvisioning.dto;

import java.util.Objects;


public class ErrorResponse {
    private String status;
    private String message;
    private long timeStamp;

    // Mã tường minh thay phần Lombok sinh tự động để biên dịch ổn định.
    public ErrorResponse(String status, String message, long timeStamp) {
        this.status = status;
        this.message = message;
        this.timeStamp = timeStamp;
    }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
    public long getTimeStamp() { return timeStamp; }
    public void setTimeStamp(long timeStamp) { this.timeStamp = timeStamp; }


    // equals/hashCode/toString tường minh thay phần @Data của Lombok sinh tự động.
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        ErrorResponse other = (ErrorResponse) o;
        return Objects.equals(status, other.status) && Objects.equals(message, other.message) && timeStamp == other.timeStamp;
    }

    @Override
    public int hashCode() {
        return Objects.hash(status, message, timeStamp);
    }

    @Override
    public String toString() {
        return "ErrorResponse(" + "status=" + status + ", message=" + message + ", timeStamp=" + timeStamp + ")";
    }
}
