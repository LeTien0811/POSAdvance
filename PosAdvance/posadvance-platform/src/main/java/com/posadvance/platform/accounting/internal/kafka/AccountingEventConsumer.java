package com.posadvance.platform.accounting.internal.kafka;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.accounting.api.AccountingEventEnvelope;
import com.posadvance.platform.accounting.internal.entity.AccountingQuarantineEvent;
import com.posadvance.platform.accounting.internal.enums.QuarantineReason;
import com.posadvance.platform.accounting.internal.processor.AccountingEventProcessor;
import com.posadvance.platform.accounting.internal.processor.ProcessResult;
import com.posadvance.platform.accounting.internal.repository.AccountingQuarantineEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

@Component
@Slf4j
@RequiredArgsConstructor
@ConditionalOnProperty(name = "accounting.kafka.consumers.enabled", havingValue = "true", matchIfMissing = false)
public class AccountingEventConsumer {

    private final AccountingEventProcessor eventProcessor;
    private final AccountingQuarantineEventRepository quarantineRepository;
    private final ObjectMapper objectMapper;

    @KafkaListener(
            topics = "${accounting.kafka.topics.events:pos.accounting.events.v1}",
            containerFactory = "accountingKafkaListenerContainerFactory",
            groupId = "${accounting.kafka.consumer.group-id:accounting-event-consumer-group}"
    )
    public void onMessage(ConsumerRecord<String, String> record, Acknowledgment acknowledgment) {
        log.info("Kafka Consumer nhận thông điệp: topic={}, partition={}, offset={}, key={}",
                record.topic(), record.partition(), record.offset(), record.key());

        AccountingEventEnvelope envelope;
        try {
            envelope = objectMapper.readValue(record.value(), AccountingEventEnvelope.class);
        } catch (Exception e) {
            log.error("POISON MESSAGE: Không thể parse JSON từ Kafka payload tại offset {}. Lưu vào Quarantine: {}",
                    record.offset(), e.getMessage());
            String quarantineKey = record.topic() + ":" + record.partition() + ":" + record.offset() + ":PARSE_ERROR";
            if (!quarantineRepository.existsByQuarantineKey(quarantineKey)) {
                AccountingQuarantineEvent q = new AccountingQuarantineEvent(
                        quarantineKey, record.topic(), record.partition(), record.offset(),
                        record.value() != null ? record.value() : "NULL",
                        QuarantineReason.PARSE_ERROR, e.getMessage(), record.key()
                );
                quarantineRepository.save(q);
            }
            // ACK offset để không làm nghẽn toàn bộ partition
            acknowledgment.acknowledge();
            return;
        }

        try {
            ProcessResult result = eventProcessor.processEvent(envelope, record.topic(), record.partition(), record.offset());

            switch (result.status()) {
                case SUCCESS, DUPLICATE_SKIPPED, SKIPPED -> {
                    log.info("Xử lý event {} thành công ({}), tiến hành ACK offset {}",
                            envelope.eventId(), result.status(), record.offset());
                    acknowledgment.acknowledge();
                }
                case PERMANENTLY_FAILED, QUARANTINED -> {
                    log.warn("Event {} ở trạng thái {}, đã cách ly/đánh dấu. Tiến hành ACK offset {}",
                            envelope.eventId(), result.status(), record.offset());
                    acknowledgment.acknowledge();
                }
                case FAILED -> {
                    log.error("Xử lý event {} thất bại tạm thời. KHÔNG ACK để Kafka thử lại: {}",
                            envelope.eventId(), result.message());
                    throw new RuntimeException("Tạm thời không thể xử lý event " + envelope.eventId() + ": " + result.message());
                }
            }
        } catch (Exception e) {
            log.error("Ngoại lệ chưa bắt trong luồng Consumer cho event {}: {}", envelope.eventId(), e.getMessage());
            throw e; // Ném ra để Spring Kafka ErrorHandler xử lý retry theo backoff
        }
    }
}

