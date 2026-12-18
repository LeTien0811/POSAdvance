package com.posadvance.platform.IdentityProvisioning.config.kafka;

import org.apache.kafka.common.TopicPartition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

import com.posadvance.platform.IdentityProvisioning.exception.InvalidKafkaEventException;

@Configuration
public class KafkaErrorConfig {
        @Bean
        DefaultErrorHandler errorHandler(
                        KafkaTemplate<String, String> kafkaTemplate) {

                DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(
                                kafkaTemplate,
                                (record, exception) -> new TopicPartition(
                                                record.topic() + ".dlt",
                                                record.partition()));

                DefaultErrorHandler handler = new DefaultErrorHandler(
                                recoverer,
                                new FixedBackOff(
                                                2_000L,
                                                3L));

                handler.addNotRetryableExceptions(
                                InvalidKafkaEventException.class);

                return handler;
        }
}
