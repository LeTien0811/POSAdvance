package com.posadvance.platform;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.data.web.config.EnableSpringDataWebSupport;

/**
 * PosAdvance Platform — Core Spring Boot Modular Monolith Application.
 * <p>
 * Consolidates POS Core domains (iam, merchant, authorization, catalog,
 * inventory, order, finance, analytics) into a single deployable unit.
 */
@SpringBootApplication
@EnableSpringDataWebSupport
public class PosAdvancePlatformApplication {

    public static void main(String[] args) {
        SpringApplication.run(PosAdvancePlatformApplication.class, args);
    }
}
