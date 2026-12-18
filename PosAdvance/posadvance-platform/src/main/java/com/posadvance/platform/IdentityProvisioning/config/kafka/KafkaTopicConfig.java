package com.posadvance.platform.IdentityProvisioning.config.kafka;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaTopicConfig {

    @Bean
    public NewTopic roleAssignmentRequestedTopic() {
        return TopicBuilder.name("identity.role-assignment.requested.v1")
                .partitions(3)
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic roleAssignmentRequestedDlt() {
        return TopicBuilder.name("identity.role-assignment.requested.v1.dlt")
                .partitions(1)
                .replicas(1)
                .build();
    }
}