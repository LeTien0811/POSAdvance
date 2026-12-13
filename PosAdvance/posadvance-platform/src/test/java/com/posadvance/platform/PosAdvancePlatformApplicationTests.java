package com.posadvance.platform;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.InputStream;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Basic unit test verifying application class presence and application.yaml integrity.
 */
class PosAdvancePlatformApplicationTests {

    @Test
    @DisplayName("Verify PosAdvancePlatformApplication class is loadable")
    void applicationClassLoads() {
        assertNotNull(PosAdvancePlatformApplication.class);
    }

    @Test
    @DisplayName("Verify application.yaml is valid YAML and free of duplicate keys")
    void applicationYamlIsValidAndFreeOfDuplicateKeys() {
        LoaderOptions loaderOptions = new LoaderOptions();
        loaderOptions.setAllowDuplicateKeys(false);
        Yaml yaml = new Yaml(new SafeConstructor(loaderOptions));
        try (InputStream is = getClass().getClassLoader().getResourceAsStream("application.yaml")) {
            assertNotNull(is, "application.yaml must exist on classpath");
            Map<String, Object> data = yaml.load(is);
            assertNotNull(data);
        } catch (Exception e) {
            throw new AssertionError("Failed to parse application.yaml: " + e.getMessage(), e);
        }
    }

    @Test
    @DisplayName("Verify component scanning produces no conflicting bean definitions")
    void verifyNoConflictingBeanDefinitions() {
        org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider scanner =
                new org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new org.springframework.core.type.filter.AnnotationTypeFilter(
                org.springframework.stereotype.Component.class));
        scanner.addIncludeFilter(new org.springframework.core.type.filter.AnnotationTypeFilter(
                org.springframework.web.bind.annotation.RestControllerAdvice.class));

        org.springframework.context.annotation.AnnotationBeanNameGenerator beanNameGenerator =
                new org.springframework.context.annotation.AnnotationBeanNameGenerator();

        java.util.Map<String, String> registeredBeans = new java.util.HashMap<>();
        for (org.springframework.beans.factory.config.BeanDefinition bd : scanner.findCandidateComponents("com.posadvance.platform")) {
            String beanName = beanNameGenerator.generateBeanName(bd, null);
            String existing = registeredBeans.put(beanName, bd.getBeanClassName());
            if (existing != null && !existing.equals(bd.getBeanClassName())) {
                org.junit.jupiter.api.Assertions.fail(
                        "Conflicting bean name '" + beanName + "' between " + existing + " and " + bd.getBeanClassName());
            }
        }
    }
}


