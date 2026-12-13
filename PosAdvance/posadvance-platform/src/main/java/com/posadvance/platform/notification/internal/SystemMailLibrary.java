package com.posadvance.platform.notification.internal;
import com.posadvance.platform.notification.api.MailContracts.*;
import com.posadvance.platform.common.exception.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import java.util.*;
/** Immutable version-1 registry. Never edit existing published entries; introduce a new version instead. */
@Component
class SystemMailLibrary {
    static final Set<String> LAYOUTS=Set.of("MINIMAL","MODERN","CORPORATE");
    static final Set<String> VARIABLES=Set.of("firstName","merchantName","sourceReference","message");
    Editor config(TemplateKey key) {
        return switch(key) {
            case GROUP_INVITATION -> new Editor("PosAdvance: Lời mời tham gia tập đoàn","Lời mời tham gia tập đoàn",
                "Xin chào {{firstName}}, bạn được mời tham gia {{merchantName}}. Đăng nhập bằng email đã xác minh.",
                "#1565C0","Xem lời mời","Không chia sẻ liên kết này.","MINIMAL");
            case MERCHANT_INVITATION -> new Editor("PosAdvance: Lời mời tham gia doanh nghiệp","Lời mời tham gia",
                "Xin chào {{firstName}}, bạn được mời tham gia {{merchantName}}. Đăng nhập bằng đúng email nhận thư và xác minh email trước khi chấp nhận.","#1565C0","Xem lời mời","Lời mời có hiệu lực theo thời hạn được ghi nhận trong hệ thống. Thư không chứa mật khẩu.","MINIMAL");
            case STORE_INVITATION -> new Editor("PosAdvance: Lời mời tham gia cửa hàng","Lời mời cửa hàng","Xin chào {{firstName}}, bạn có lời mời tham gia cửa hàng.","#1565C0","Xem lời mời","Không chia sẻ liên kết này.","MINIMAL");
            default -> new Editor("PosAdvance: "+key.name(),"Thông báo PosAdvance","{{message}}","#1565C0","Xem chi tiết","Thông báo tham chiếu {{sourceReference}}.","MINIMAL");
        };
    }
    void validateForKey(Editor c,TemplateKey key) {
        validate(c);if(key==null)throw bad("TEMPLATE_KEY_REQUIRED");
        Set<String> allowed=switch(key){case MERCHANT_INVITATION,GROUP_INVITATION->Set.of("firstName","merchantName");case STORE_INVITATION->Set.of("firstName");default->Set.of("message","sourceReference");};
        for(String text:List.of(c.subject(),c.heading(),c.body(),c.ctaLabel(),c.footer())) {
            var matcher=java.util.regex.Pattern.compile("\\{\\{([^{}]+)}}").matcher(text);
            while(matcher.find())if(!allowed.contains(matcher.group(1)))throw bad("UNKNOWN_TEMPLATE_VARIABLE_FOR_KEY");
        }
    }
    boolean requiresAction(TemplateKey k) {return k==TemplateKey.MERCHANT_INVITATION || k==TemplateKey.STORE_INVITATION || k==TemplateKey.GROUP_INVITATION;}
    String id(TemplateKey key) {return "system:"+key.name()+":1";}
    void validate(Editor c) {
        if(c==null || c.subject()==null || c.subject().isBlank() || c.subject().length()>200 || c.subject().contains("\n") || c.subject().contains("\r")
            || c.heading()==null || c.heading().isBlank() || c.heading().length()>240 || c.body()==null || c.body().isBlank() || c.body().length()>8000
            || c.brandColor()==null || !c.brandColor().matches("#[0-9A-Fa-f]{6}") || !LAYOUTS.contains(c.layout())
            || c.ctaLabel()==null || c.ctaLabel().isBlank() || c.ctaLabel().length()>100 || c.footer()==null || c.footer().length()>1000)
            throw bad("INVALID_TEMPLATE_INPUT");
        for(String text:List.of(c.subject(),c.heading(),c.body(),c.ctaLabel(),c.footer())) {
            var m=java.util.regex.Pattern.compile("\\{\\{([^{}]+)}}").matcher(text);
            String rest=text;
            while(m.find()) {if(!VARIABLES.contains(m.group(1))) throw bad("UNKNOWN_TEMPLATE_VARIABLE");rest=rest.replace(m.group(),"");}
            if(rest.contains("{{") || rest.contains("}}") || text.contains("${") || text.contains("#{")) throw bad("INVALID_TEMPLATE_EXPRESSION");
        }
    }
    static BusinessException bad(String s) {return new BusinessException(s,HttpStatus.UNPROCESSABLE_ENTITY);}
}
