package com.posadvance.platform.workflow.internal;
import org.junit.jupiter.api.*;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.*;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
/** Simulated already-validated security context; not a signature/Keycloak/Gateway test. */
class WorkflowMachineGuardContractTest {
    private final WorkflowMachineGuard guard=new WorkflowMachineGuard();private final MockHttpServletRequest request=new MockHttpServletRequest();
    @BeforeEach void setup(){for(var entry:Map.of("issuer","https://test.invalid/realm","audience","core","clientId","bridge","subject","machine").entrySet())ReflectionTestUtils.setField(guard,entry.getKey(),entry.getValue());RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));}
    private void principal(String client,String scope){var jwt=Jwt.withTokenValue("synthetic").header("alg","RS256").claim("iss","https://test.invalid/realm").audience(List.of("core")).subject("machine").claim("azp",client).claim("scope",scope).build();SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt,List.of()));}
    @AfterEach void clear(){RequestContextHolder.resetRequestAttributes();SecurityContextHolder.clearContext();}
    @Test void exactConfiguredMachineAccepted(){request.addHeader("Authorization","Bearer synthetic");principal("bridge","workflow.bridge");assertDoesNotThrow(guard::require);}
    @Test void sessionOrCookieCannotReplaceBearer(){principal("bridge","workflow.bridge");assertThrows(RuntimeException.class,guard::require);}
    @Test void foreignClientAndMissingScopeDenied(){request.addHeader("Authorization","Bearer synthetic");principal("other","workflow.bridge");assertThrows(RuntimeException.class,guard::require);principal("bridge","openid");assertThrows(RuntimeException.class,guard::require);}
    @Test void absentConfigurationDenied(){request.addHeader("Authorization","Bearer synthetic");principal("bridge","workflow.bridge");ReflectionTestUtils.setField(guard,"subject","");assertThrows(RuntimeException.class,guard::require);}
}
