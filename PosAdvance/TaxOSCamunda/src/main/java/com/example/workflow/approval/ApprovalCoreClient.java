package com.example.workflow.approval;
import io.camunda.client.CamundaClient;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import java.net.*;
import java.net.http.*;
import java.time.Duration;
import java.nio.charset.StandardCharsets;
import java.util.*;
@Component @ConditionalOnProperty(name="workflow.bridge.enabled",havingValue="true")
class ApprovalCoreClient {
    private final CamundaClient camunda;
    ApprovalCoreClient(CamundaClient camunda){this.camunda=camunda;}
    @Value("${workflow.bridge.core-url:}") private String base;
    @Value("${workflow.bridge.token-url:}") private String tokenUrl;
    @Value("${workflow.bridge.client-id:}") private String clientId;
    @Value("${workflow.bridge.client-secret:}") private String secret;
    @Value("${workflow.bridge.loopback-http:false}") private boolean loopbackHttp;
    private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build();
    private URI trusted(String value){var uri=URI.create(value);if(uri.getUserInfo()!=null || uri.getFragment()!=null || uri.getHost()==null || (!"https".equals(uri.getScheme()) && !(loopbackHttp && "http".equals(uri.getScheme()) && Set.of("localhost","127.0.0.1","::1").contains(uri.getHost()))))throw new IllegalStateException("WORKFLOW_BRIDGE_ORIGIN_NOT_CONFIGURED");return uri;}
    private String token() throws Exception {if(clientId.isBlank() || secret.isBlank())throw new IllegalStateException("WORKFLOW_MACHINE_CLIENT_NOT_CONFIGURED");String body="grant_type=client_credentials&client_id="+encode(clientId)+"&client_secret="+encode(secret)+"&scope=workflow.bridge";var response=http.send(HttpRequest.newBuilder(trusted(tokenUrl)).timeout(Duration.ofSeconds(10)).header("Content-Type","application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString(body)).build(),HttpResponse.BodyHandlers.ofString());if(response.statusCode()!=200)throw new IllegalStateException("WORKFLOW_MACHINE_TOKEN_FAILED");Object token=camunda.getConfiguration().getJsonMapper().fromJsonAsMap(response.body()).get("access_token");if(!(token instanceof String value) || value.isBlank())throw new IllegalStateException("WORKFLOW_MACHINE_TOKEN_MISSING");return value;}
    <T>T post(String path,Object input,Class<T> output){try{var json=camunda.getConfiguration().getJsonMapper();var response=http.send(HttpRequest.newBuilder(trusted(base.replaceAll("/+$","")+"/api/internal/workflow"+path)).timeout(Duration.ofSeconds(20)).header("Authorization","Bearer "+token()).header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(json.toJson(input))).build(),HttpResponse.BodyHandlers.ofString());if(response.statusCode()<200 || response.statusCode()>=300)throw new IllegalStateException("WORKFLOW_CORE_REJECTED_"+response.statusCode());return json.fromJson(response.body(),output);}catch(InterruptedException ex){Thread.currentThread().interrupt();throw new IllegalStateException("WORKFLOW_CORE_INTERRUPTED");}catch(Exception ex){throw new IllegalStateException("WORKFLOW_CORE_UNAVAILABLE");}}
    private String encode(String value){return URLEncoder.encode(value,StandardCharsets.UTF_8);}
}
