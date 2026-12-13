package com.posadvance.platform.common.enums;

public interface StringEnum {
    String name();

    default String asString() {
        return name();
    }
}
