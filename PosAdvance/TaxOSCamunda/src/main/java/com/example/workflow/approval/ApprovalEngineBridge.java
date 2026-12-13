package com.example.workflow.approval;
import io.camunda.client.CamundaClient;
import io.camunda.client.annotation.JobWorker;
import io.camunda.client.api.response.ActivatedJob;
import io.camunda.client.api.search.response.UserTask;
import com.example.workflow.approval.ApprovalBridgeContracts.*;
import org.springframework.stereotype.Component;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import java.util.*;

/** Enabled only after deployed definition, machine identity and timeout/reconciliation UAT are verified. */
@org.springframework.scheduling.annotation.EnableScheduling
@Component @ConditionalOnProperty(name="workflow.bridge.enabled",havingValue="true")
class ApprovalEngineBridge {
    private final CamundaClient engine;private final ApprovalCoreClient core;
    ApprovalEngineBridge(CamundaClient engine,ApprovalCoreClient core){this.engine=engine;this.core=core;}
    @Scheduled(fixedDelayString="${workflow.bridge.poll-ms:5000}") public void dispatch(){for(var d:core.post("/dispatch/claim",Map.of(),Dispatch[].class)){Witness witness;try{witness=execute(d);}catch(RuntimeException ex){witness=witness(d,"UNKNOWN",d.processInstanceKey(),d.userTaskKey(),null,null,null,null,null);}core.post("/witness",witness,Result.class);}}
    private Witness execute(Dispatch d){
        Long process=d.processInstanceKey();
        if(process==null){
            var found=engine.newProcessInstanceSearchRequest().filter(f->f.businessId(d.requestId()).processDefinitionKey(d.definitionKey())).send().join().items();
            if(found.size()>1)throw new IllegalStateException("DUPLICATE_WORKFLOW_INSTANCE");
            if(found.size()==1)process=found.getFirst().getProcessInstanceKey();
            else if("START".equals(d.kind()) && !d.reconcileOnly())process=engine.newCreateInstanceCommand().processDefinitionKey(d.definitionKey()).variables(Map.of("requestId",d.requestId())).businessId(d.requestId()).send().join().getProcessInstanceKey();
            else return witness(d,"UNKNOWN",null,null,null,null,null,null,null);
        }
        var instance=engine.newProcessInstanceGetRequest(process).send().join();
        if(!d.requestId().equals(instance.getBusinessId()) || !Objects.equals(d.definitionKey(),instance.getProcessDefinitionKey()))throw new IllegalStateException("WORKFLOW_CORRELATION_MISMATCH");
        if("CANCEL".equals(d.kind())){
            if("CANCELED".equals(instance.getState().name()))return witness(d,"CANCELLED",process,d.userTaskKey(),null,null,null,null,null);
            if(!d.reconcileOnly())engine.newCancelInstanceCommand(process).send().join();
            return witness(d,"UNKNOWN",process,d.userTaskKey(),null,null,null,null,null);
        }
        UserTask task;
        if(d.userTaskKey()!=null)task=engine.newUserTaskGetRequest(d.userTaskKey()).send().join();
        else {Long key=process;var tasks=engine.newUserTaskSearchRequest().filter(f->f.processInstanceKey(key).elementId("approval")).send().join().items();if(tasks.size()!=1)return witness(d,"UNKNOWN",process,null,null,null,null,null,null);task=tasks.getFirst();}
        if(!Objects.equals(process,task.getProcessInstanceKey()) || !Objects.equals(d.definitionKey(),task.getProcessDefinitionKey()) || !"approval".equals(task.getElementId()))throw new IllegalStateException("TASK_SCOPE_MISMATCH");
        String state=task.getState().name();
        if("START".equals(d.kind()))return witness(d,"TASK_READY",process,task.getUserTaskKey(),"approval",state,null,null,task.getAssignee());
        if("ASSIGN".equals(d.kind())) {
            if(Objects.equals(d.assignee(),task.getAssignee()))return witness(d,"ASSIGNED",process,task.getUserTaskKey(),"approval",state,null,null,task.getAssignee());
            if(!d.reconcileOnly() && "CREATED".equals(state))engine.newAssignUserTaskCommand(task.getUserTaskKey()).assignee(d.assignee()).send().join();
            return witness(d,"UNKNOWN",process,task.getUserTaskKey(),"approval",state,null,null,null);
        }
        if("COMPLETE".equals(d.kind())) {
            if("COMPLETED".equals(state)) {
                Long key=process;var vars=engine.newVariableSearchRequest().filter(f->f.processInstanceKey(key)).send().join().items();
                Map<String,Object> values=new HashMap<>();for(var v:vars)if(Objects.equals(v.getScopeKey(),key))values.put(v.getName(),engine.getConfiguration().getJsonMapper().fromJson(v.getValue(),Object.class));
                return witness(d,"COMPLETED",process,task.getUserTaskKey(),"approval",state,Objects.toString(values.get("decisionRef"),null),Objects.toString(values.get("decision"),null),task.getAssignee());
            }
            if(!d.reconcileOnly() && "CREATED".equals(state)) {
                if(!Objects.equals(d.assignee(),task.getAssignee()))engine.newAssignUserTaskCommand(task.getUserTaskKey()).assignee(d.assignee()).send().join();
                engine.newCompleteUserTaskCommand(task.getUserTaskKey()).variables(Map.of("decisionRef",d.decisionRef(),"decision",d.decision())).send().join();
            }
            return witness(d,"UNKNOWN",process,task.getUserTaskKey(),"approval",state,null,null,null);
        }
        throw new IllegalStateException("UNSUPPORTED_DISPATCH");
    }
    private Witness witness(Dispatch d,String outcome,Long process,Long task,String element,String state,String ref,String decision,String assignee){return new Witness(d.deliveryId(),d.leaseToken(),UUID.randomUUID().toString(),d.requestId(),outcome,d.definitionKey(),process,task,element,state,ref,decision,assignee);}
    @JobWorker(type="posadvance-approved-apply") public Map<String,Object> apply(ActivatedJob job){
        var vars=job.getVariablesAsMap();String request=Objects.toString(vars.get("requestId"),"");String decision=Objects.toString(vars.get("decisionRef"),"");
        var result=core.post("/apply",new Apply(request,job.getProcessInstanceKey(),job.getProcessDefinitionKey(),job.getKey(),job.getElementId(),decision),Result.class);
        if(!"APPLIED".equals(result.status()))throw new IllegalStateException("SOURCE_NOT_APPLIED");return Map.of();
    }
}
