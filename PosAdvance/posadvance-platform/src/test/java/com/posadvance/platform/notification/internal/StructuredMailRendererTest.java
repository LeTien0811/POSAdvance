package com.posadvance.platform.notification.internal;
import com.posadvance.platform.notification.api.MailContracts.*;
import com.posadvance.platform.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
class StructuredMailRendererTest {
    private final SystemMailLibrary library=new SystemMailLibrary();private final StructuredMailRenderer renderer=new StructuredMailRenderer(library);
    @Test void invitationAlwaysKeepsServerActionAndEscapesVariables() {
        var result=renderer.render(library.config(TemplateKey.MERCHANT_INVITATION),TemplateKey.MERCHANT_INVITATION,Map.of("firstName","<script>x</script>","merchantName","A&B"),"https://example.invalid/invite#token=synthetic");
        assertTrue(result.html().contains("&lt;script&gt;"));assertFalse(result.html().contains("<script>"));assertTrue(result.plainText().contains("https://example.invalid/invite#token=synthetic"));assertEquals("RenderedMail[redacted]",result.toString());
    }
    @Test void cannotRemoveRequiredAction() {assertThrows(BusinessException.class,()->renderer.render(library.config(TemplateKey.MERCHANT_INVITATION),TemplateKey.MERCHANT_INVITATION,Map.of("firstName","A","merchantName","B"),null));}
    @Test void javascriptActionIsRejected() {assertThrows(BusinessException.class,()->renderer.render(library.config(TemplateKey.MERCHANT_INVITATION),TemplateKey.MERCHANT_INVITATION,Map.of("firstName","A","merchantName","B"),"javascript:alert(1)"));}
    @Test void unknownVariablesAndExpressionsAreRejected() {
        var c=library.config(TemplateKey.GENERAL_NOTIFICATION);
        assertThrows(BusinessException.class,()->library.validate(new Editor(c.subject(),c.heading(),"{{token}}",c.brandColor(),c.ctaLabel(),c.footer(),c.layout())));
        assertThrows(BusinessException.class,()->library.validate(new Editor(c.subject(),c.heading(),"${runtime.exec()}",c.brandColor(),c.ctaLabel(),c.footer(),c.layout())));
    }
    @Test void missingVariableFailsInsteadOfSilentFallback() {assertThrows(BusinessException.class,()->renderer.render(library.config(TemplateKey.MERCHANT_INVITATION),TemplateKey.MERCHANT_INVITATION,Map.of(),"https://example.invalid/a"));}
    @Test void layoutRegistryContainsThreeImmutableLayouts() {assertEquals(java.util.Set.of("MINIMAL","MODERN","CORPORATE"),SystemMailLibrary.LAYOUTS);assertThrows(UnsupportedOperationException.class,()->SystemMailLibrary.LAYOUTS.add("CUSTOM"));}
}
