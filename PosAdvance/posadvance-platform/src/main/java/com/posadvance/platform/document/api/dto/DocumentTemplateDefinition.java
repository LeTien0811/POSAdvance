package com.posadvance.platform.document.api.dto;

import java.util.List;

public record DocumentTemplateDefinition(List<Field> fields, List<Mapping> mappings) {
    public enum FieldType {
        TEXT, INTEGER, DECIMAL, BOOLEAN, DATE, INSTANT
    }

    public enum FieldSource {
        INPUT, SOURCE
    }

    public record Field(String key, String label, FieldType type, boolean required, boolean readOnly,
            String repeatGroup, FieldSource source) {}

    /** Values are field references only. Formatting and expressions are excluded from this contract. */
    public record Mapping(String placeholder, String sourcePath) {}
}
