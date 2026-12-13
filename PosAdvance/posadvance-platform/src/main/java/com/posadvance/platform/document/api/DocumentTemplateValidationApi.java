package com.posadvance.platform.document.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.posadvance.platform.document.api.dto.DocumentTemplateDefinition;
import com.posadvance.platform.document.api.dto.DocumentTemplateDefinition.FieldType;
import java.util.Map;

/** Validation only. Source fields and placeholder inventory come from trusted server-side adapters. */
public interface DocumentTemplateValidationApi {
    /** Placeholder inventory maps each tag to its repeat group, or the empty string for a scalar. */
    void validateDefinition(DocumentTemplateDefinition definition, Map<String, FieldType> allowedSourceFields,
            Map<String, String> placeholders);

    /** Validates structured sample data after the definition has been validated. */
    void validateSample(DocumentTemplateDefinition definition, JsonNode sample);
}
