package com.posadvance.platform.notification.internal;

import com.posadvance.platform.notification.api.MailContracts.*;
import org.springframework.stereotype.Component;
import lombok.RequiredArgsConstructor;
import java.util.*;

@Component
@RequiredArgsConstructor
class StructuredMailRenderer {
    private final SystemMailLibrary library;

    Rendered render(Editor c,TemplateKey key,Map<String,String> vars,String actionUrl) {
        library.validateForKey(c,key);
        if(vars==null || vars.entrySet().stream().anyMatch(e->!SystemMailLibrary.VARIABLES.contains(e.getKey()) || e.getValue()==null || e.getValue().length()>8000))
            throw SystemMailLibrary.bad("INVALID_TEMPLATE_VARIABLES");
        String subject=interpolate(c.subject(),vars),heading=interpolate(c.heading(),vars),body=interpolate(c.body(),vars),footer=interpolate(c.footer(),vars);
        if(subject.contains("\r") || subject.contains("\n") || subject.length()>998) throw SystemMailLibrary.bad("INVALID_SUBJECT");
        if(library.requiresAction(key) && (actionUrl==null || actionUrl.isBlank())) throw SystemMailLibrary.bad("REQUIRED_ACTION_MISSING");
        if(actionUrl!=null) {
            java.net.URI u;
            try{u=java.net.URI.create(actionUrl);}catch(IllegalArgumentException ex){throw SystemMailLibrary.bad("INVALID_ACTION_URL");}
            if(!Set.of("https","http").contains(u.getScheme()) || u.getHost()==null || u.getUserInfo()!=null)
                throw SystemMailLibrary.bad("INVALID_ACTION_URL");
        }
        String label=interpolate(c.ctaLabel(),vars);
        String action=actionUrl==null?"":"<p><a href='"+escape(actionUrl)+"'>"+escape(label)+"</a></p>";
        String width="MINIMAL".equals(c.layout())?"600":"680";
        String skin=switch(c.layout()){case "MODERN"->"background:#f4f7fb;padding:24px;border-radius:12px;";case "CORPORATE"->"border:1px solid #ddd;padding:32px;font-family:Arial,sans-serif;";default->"padding:16px;font-family:system-ui,sans-serif;";};
        String html="<!doctype html><html><body><main style='max-width:"+width+"px;margin:auto;"+skin+"border-top:4px solid "+c.brandColor()+"'><h1>"+escape(heading)+"</h1><p>"+escape(body).replace("\n","<br>")+"</p>"+action+"<footer>"+escape(footer)+"</footer></main></body></html>";
        return new Rendered(subject,html,heading+"\n"+body+(actionUrl==null?"":"\n"+label+": "+actionUrl)+"\n"+footer);
    }

    private String interpolate(String s, Map<String, String> vars) {
        var m = java.util.regex.Pattern.compile("\\{\\{([^{}]+)}}").matcher(s);
        var out = new StringBuffer();
        while (m.find()) {
            String v = vars.get(m.group(1));
            if (v == null)
                throw SystemMailLibrary.bad("REQUIRED_VARIABLE_MISSING");
            m.appendReplacement(out, java.util.regex.Matcher.quoteReplacement(v));
        }
        m.appendTail(out);
        return out.toString();
    }

    static String escape(String s) {return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;").replace("'","&#39;");}
}
