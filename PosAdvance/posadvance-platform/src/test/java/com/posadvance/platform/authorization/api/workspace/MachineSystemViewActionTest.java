package com.posadvance.platform.authorization.api.workspace;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.assertEquals;

class MachineSystemViewActionTest {
    @Test
    void projectsOnlyMatchingSystemActions() {
        assertEquals(
                List.of(new ViewActionCatalogue.View("AI_RULE_GOVERNANCE", List.of("READ", "CREATE")),
                        new ViewActionCatalogue.View("AI_KNOWLEDGE_REVIEW", List.of("APPROVE_DOCUMENT")),
                        new ViewActionCatalogue.View("AI_JOBS", List.of("CANCEL", "READ_DLQ"))),
                ViewActionCatalogue.systemViews(Set.of(
                        "machine.rule.read", "machine.rule.create", "machine.legal.approve",
                        "machine.job.cancel", "machine.job.replay.admin",
                        "machine.worker.claim")));
    }
}
