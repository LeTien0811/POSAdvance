package com.posadvance.platform.workflow.internal;
import com.posadvance.platform.workflow.api.ApprovalCommandHandler;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import lombok.RequiredArgsConstructor;
@Component @RequiredArgsConstructor
class ApprovalCommandRegistry {
    private final ObjectProvider<ApprovalCommandHandler> handlers;
    ApprovalCommandHandler handler(String type){var list=handlers.orderedStream().filter(h->h.types().contains(type)).toList();if(list.size()!=1)throw new IllegalStateException("APPROVAL_HANDLER_UNAVAILABLE_OR_AMBIGUOUS");return list.getFirst();}
}
