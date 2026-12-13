package com.posadvance.platform.policy.internal.registry;

import com.posadvance.platform.policy.internal.persistence.entity.PolicyVersionParameterEntity;
import com.posadvance.platform.policy.internal.registry.PolicyParameterInput;

import org.springframework.stereotype.Component;
import java.util.*;

@Component
public class PolicyParameterAssembler {
    public List<PolicyVersionParameterEntity> createRows(UUID versionId, Collection<PolicyParameterInput> inputs) {
        List<PolicyVersionParameterEntity> rows = new ArrayList<>();
        for (PolicyParameterInput input : inputs) {
            PolicyVersionParameterEntity row = new PolicyVersionParameterEntity();
            row.setId(UUID.randomUUID());
            row.setVersionId(versionId);
            row.setParameterKey(input.key());
            row.setValueDecimal(input.decimalValue());
            row.setValueBoolean(input.booleanValue());
            row.setValueText(input.textValue());
            row.setValueUnit(input.unit());
            rows.add(row);
        }
        return rows;
    }

    public List<PolicyParameterInput> inputFromRows(List<PolicyVersionParameterEntity> rows) {
        return rows.stream().map(r -> new PolicyParameterInput(r.getParameterKey(), r.getValueDecimal(),
                r.getValueBoolean(), r.getValueText(), r.getValueUnit())).toList();
    }
}
