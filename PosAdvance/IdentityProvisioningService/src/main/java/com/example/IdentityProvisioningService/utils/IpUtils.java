package com.example.IdentityProvisioningService.utils;

import org.springframework.http.server.reactive.ServerHttpRequest;
import java.net.InetAddress;
import java.net.UnknownHostException;

public class IpUtils {

    /**
     * Trích xuất địa chỉ IP thực từ HTTP Request chống IP Spoofing.
     * Duyệt chuỗi X-Forwarded-For từ phải sang trái, bỏ qua các dải IP Private/Nội
     * bộ.
     */
    public static String extractRealIp(ServerHttpRequest request) {
        // Thử lấy từ X-Forwarded-For
        String xff = request.getHeaders().getFirst("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            String[] ips = xff.split(",");
            // Duyệt từ phải qua trái (ngược chuỗi proxy)
            for (int i = ips.length - 1; i >= 0; i--) {
                String ip = ips[i].trim();
                if (isValidPublicIp(ip)) {
                    return ip;
                }
            }
            // Nếu toàn bộ chuỗi đều là IP nội bộ, trả về IP đầu tiên (trái ngoài cùng) của
            // client
            return ips[0].trim();
        }

        // Thử lấy từ True-Client-IP (Cloudflare, Akamai...)
        String trueClientIp = request.getHeaders().getFirst("True-Client-IP");
        if (trueClientIp != null && !trueClientIp.isBlank() && isValidPublicIp(trueClientIp.trim())) {
            return trueClientIp.trim();
        }

        // Mặc định lấy remote address nếu không có proxy hoặc proxy nội bộ
        if (request.getRemoteAddress() != null) {
            return request.getRemoteAddress().getAddress().getHostAddress();
        }

        return "";
    }

    /**
     * Kiểm tra xem địa chỉ IP có phải là IP công khai (Public IP) hợp lệ hay không.
     * Trả về false nếu là IP Private (mạng nội bộ), link-local, loopback hoặc sai
     * định dạng.
     */
    public static boolean isValidPublicIp(String ip) {
        if (ip == null || ip.isBlank()) {
            return false;
        }

        try {
            InetAddress address = InetAddress.getByName(ip);
            // Bỏ qua loopback (127.0.0.1, ::1)
            // Bỏ qua site-local (10.x.x.x, 192.168.x.x, 172.16-31.x.x)
            // Bỏ qua link-local (169.254.x.x)
            return !address.isLoopbackAddress() && !address.isSiteLocalAddress() && !address.isLinkLocalAddress();
        } catch (UnknownHostException e) {
            return false;
        }
    }
}
