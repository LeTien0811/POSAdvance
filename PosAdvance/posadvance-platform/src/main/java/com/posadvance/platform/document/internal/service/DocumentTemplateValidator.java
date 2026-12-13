package com.posadvance.platform.document.internal.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.document.api.DocumentTemplateValidationApi;
import com.posadvance.platform.document.api.dto.DocumentTemplateDefinition;
import com.posadvance.platform.document.api.dto.DocumentTemplateDefinition.Field;
import com.posadvance.platform.document.api.dto.DocumentTemplateDefinition.FieldSource;
import com.posadvance.platform.document.api.dto.DocumentTemplateDefinition.FieldType;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
class DocumentTemplateValidator implements DocumentTemplateValidationApi {
    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_]{0,99}");

    @Override
    public void validateDefinition(DocumentTemplateDefinition definition, Map<String, FieldType> allowedSourceFields,
            Map<String, String> placeholders) {
        if (allowedSourceFields == null || placeholders == null || definition == null
                || definition.mappings() == null || definition.mappings().isEmpty()) {
            throw invalid("DOCUMENT_MAPPING_REQUIRED");
        }
        
        Map<String, Field> fields = indexFields(definition);
        for (var entry : fields.entrySet()) {
            Field field = entry.getValue();
            FieldType trustedType = allowedSourceFields.get(entry.getKey());
            if (field.source() == FieldSource.SOURCE) {
                if (!field.readOnly() || trustedType != field.type()) {
                    throw invalid("DOCUMENT_SOURCE_FIELD_NOT_ALLOWED");
                }
            } else if (trustedType != null || field.readOnly()) {
                throw invalid("DOCUMENT_INPUT_FIELD_NOT_ALLOWED");
            }
        }

        Set<String> mappedTags = new HashSet<>();
        Set<String> mappedPaths = new HashSet<>();
        for (var mapping : definition.mappings()) {
            if (mapping == null || !identifier(mapping.placeholder()) || mapping.sourcePath() == null
                    || !mappedTags.add(mapping.placeholder())) {
                throw invalid("DOCUMENT_INVALID_MAPPING");
            }
            Field field = fields.get(mapping.sourcePath());
            String group = placeholders.get(mapping.placeholder());
            if (field == null || group == null) {
                throw invalid("DOCUMENT_UNKNOWN_FIELD_OR_PLACEHOLDER");
            }
            String expectedGroup = field.repeatGroup() == null ? "" : field.repeatGroup();
            if (!expectedGroup.equals(group)) {
                throw invalid("DOCUMENT_REPEAT_GROUP_MISMATCH");
            }
            mappedPaths.add(mapping.sourcePath());
        }

        if (!mappedTags.equals(placeholders.keySet())) {
            throw invalid("DOCUMENT_UNMAPPED_PLACEHOLDER");
        }
        for (var entry : fields.entrySet()) {
            if (entry.getValue().required() && !mappedPaths.contains(entry.getKey())) {
                throw invalid("DOCUMENT_REQUIRED_FIELD_NOT_MAPPED");
            }
        }
    }

    @Override
    public void validateSample(DocumentTemplateDefinition definition, JsonNode sample) {
        Map<String, Field> fields = indexFields(definition);
        if (sample == null || !sample.isObject()) {
            throw invalid("DOCUMENT_SAMPLE_OBJECT_REQUIRED");
        }
        for (Field field : fields.values()) {
            String group = field.repeatGroup();
            if (group == null) {
                validateValue(field, sample.get(field.key()));
                continue;
            }
            JsonNode rows = sample.get(group);
            if (rows == null || rows.isNull()) {
                if (field.required()) throw invalid("DOCUMENT_REQUIRED_REPEAT_GROUP");
                continue;
            }
            if (!rows.isArray() || (field.required() && rows.isEmpty())) {
                throw invalid("DOCUMENT_INVALID_REPEAT_GROUP");
            }
            for (JsonNode row : rows) {
                if (!row.isObject()) throw invalid("DOCUMENT_REPEAT_ROW_OBJECT_REQUIRED");
                validateValue(field, row.get(field.key()));
            }
        }
    }

    private Map<String, Field> indexFields(DocumentTemplateDefinition definition) {
        if (definition == null || definition.fields() == null || definition.fields().isEmpty()) {
            throw invalid("DOCUMENT_SCHEMA_REQUIRED");
        }
        Map<String, Field> fields = new HashMap<>();
        Set<String> groups = new HashSet<>();
        for (Field field : definition.fields()) {
            if (field == null || !identifier(field.key()) || field.type() == null || field.source() == null
                    || field.label() == null || field.label().isBlank()) {
                throw invalid("DOCUMENT_INVALID_FIELD");
            }
            String path = field.key();
            if (field.repeatGroup() != null) {
                if (!identifier(field.repeatGroup())) throw invalid("DOCUMENT_INVALID_REPEAT_GROUP");
                groups.add(field.repeatGroup());
                path = field.repeatGroup() + "[]." + field.key();
            }
            if (fields.putIfAbsent(path, field) != null) {
                throw invalid("DOCUMENT_DUPLICATE_FIELD");
            }
        }
        for (String group : groups) {
            if (fields.containsKey(group)) throw invalid("DOCUMENT_REPEAT_GROUP_CONFLICT");
        }
        return fields;
    }

    private void validateValue(Field field, JsonNode value) {
        if (value == null || value.isNull()) {
            if (field.required()) throw invalid("DOCUMENT_REQUIRED_FIELD");
            return;
        }
        boolean valid = switch (field.type()) {
            case TEXT -> value.isTextual() && (!field.required() || !value.textValue().isBlank());
            case INTEGER -> value.isIntegralNumber();
            case DECIMAL -> value.isNumber() && (!value.isFloatingPointNumber() || value.isBigDecimal());
            case BOOLEAN -> value.isBoolean();
            case DATE, INSTANT -> validDate(field.type(), value);
        };
        if (!valid) throw invalid("DOCUMENT_INVALID_SAMPLE_FIELD_TYPE");
    }

    private boolean validDate(FieldType type, JsonNode value) {
        if (!value.isTextual()) return false;
        try {
            if (type == FieldType.DATE) LocalDate.parse(value.textValue());
            else Instant.parse(value.textValue());
            return true;
        } catch (DateTimeParseException invalidDate) {
            return false;
        }
    }

    private boolean identifier(String value) {
        return value != null && IDENTIFIER.matcher(value).matches();
    }

    private BusinessException invalid(String code) {
        return new BusinessException(code, HttpStatus.BAD_REQUEST);
    }
}
