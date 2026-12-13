package com.posadvance.platform.common.config;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.flywaydb.core.api.output.MigrateResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;
import java.util.Arrays;

/**
 * Chạy migration Core trước khi Hibernate kiểm tra schema.
 * Baseline legacy là thao tác riêng sau khi đối chiếu schema và history thật.
 */
@Configuration
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "spring.flyway.enabled", havingValue = "true")
public class FlywayConfig {

    private static final Logger log = LoggerFactory.getLogger(FlywayConfig.class);

    @Value("${spring.flyway.default-schema:merchants_schema}")
    private String defaultSchema;

    @Value("${spring.flyway.schemas:merchants_schema,authorization_schema,catalog_schema,product_schema,order_schema,finance_schema,accounting_schema}")
    private String schemas;

    @Value("${spring.flyway.create-schemas:true}")
    private boolean createSchemas;

    @Value("${spring.flyway.clean-disabled:true}")
    private boolean cleanDisabled;

    @Value("${spring.flyway.baseline-on-migrate:false}")
    private boolean baselineOnMigrate;

    @Value("${spring.flyway.table:flyway_schema_history}")
    private String table;

    @Value("${spring.flyway.locations:classpath:db/migration}")
    private String locations;

    @Value("${spring.flyway.validate-on-migrate:true}")
    private boolean validateOnMigrate;

    @Bean
    public Flyway flyway(DataSource dataSource) {
        if (baselineOnMigrate || !validateOnMigrate || !cleanDisabled) {
            throw new IllegalStateException(
                    "Core Flyway requires baseline-on-migrate=false, validate-on-migrate=true and clean-disabled=true");
        }

        String[] schemaArray = Arrays.stream(schemas.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toArray(String[]::new);

        String[] locationArray = Arrays.stream(locations.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toArray(String[]::new);

        log.info("Initializing Core Flyway: defaultSchema={}, schemas={}",
                defaultSchema, Arrays.toString(schemaArray));

        FluentConfiguration config = Flyway.configure()
                .dataSource(dataSource)
                .defaultSchema(defaultSchema)
                .schemas(schemaArray)
                .createSchemas(createSchemas)
                .cleanDisabled(cleanDisabled)
                .baselineOnMigrate(baselineOnMigrate)
                .table(table)
                .locations(locationArray)
                .validateOnMigrate(validateOnMigrate)
                .loggers("slf4j");

        Flyway flyway = config.load();
        // Để Flyway báo lỗi checksum và dừng khởi động, giữ nguyên history.
        MigrateResult result = flyway.migrate();
        log.info("Flyway migration finished. Success: {}, Executed migrations: {}, Target schema version: {}",
                result.success, result.migrationsExecuted, result.targetSchemaVersion);

        return flyway;
    }

    /**
     * Guarantees that LocalContainerEntityManagerFactoryBean (Hibernate)
     * bean definition depends on 'flyway', ensuring Flyway migrations run
     * BEFORE Hibernate schema validation (ddl-auto: validate).
     */
    @Bean
    public static BeanFactoryPostProcessor entityManagerFactoryDependsOnFlyway() {
        return beanFactory -> {
            for (String beanName : beanFactory.getBeanDefinitionNames()) {
                if (beanName.equals("entityManagerFactory") || beanName.endsWith("EntityManagerFactory")) {
                    BeanDefinition bd = beanFactory.getBeanDefinition(beanName);
                    String[] dependsOn = bd.getDependsOn();
                    if (dependsOn == null || dependsOn.length == 0) {
                        bd.setDependsOn("flyway");
                    } else if (Arrays.stream(dependsOn).noneMatch("flyway"::equals)) {
                        String[] newDependsOn = Arrays.copyOf(dependsOn, dependsOn.length + 1);
                        newDependsOn[dependsOn.length] = "flyway";
                        bd.setDependsOn(newDependsOn);
                    }
                    log.debug("Configured bean '{}' to depend on 'flyway'", beanName);
                }
            }
        };
    }
}
