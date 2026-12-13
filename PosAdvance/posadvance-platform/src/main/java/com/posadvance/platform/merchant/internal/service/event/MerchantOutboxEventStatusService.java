package com.posadvance.platform.merchant.internal.service.event;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.dto.MerchantEventsOutboxStatus;
import com.posadvance.platform.merchant.internal.entity.MerchantOutboxEvent;
import com.posadvance.platform.merchant.internal.repository.MerchantOutboxEventsRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@Slf4j
@RequiredArgsConstructor
public class MerchantOutboxEventStatusService {
    private final MerchantOutboxEventsRepository outboxEventsRepository;

    @Transactional
    public void markPublished(String eventId) {
        MerchantOutboxEvent event = outboxEventsRepository
                .findById(eventId)
                .orElseThrow(() -> new BusinessException("Event not found", HttpStatus.NOT_FOUND));

        event.setStatus(MerchantEventsOutboxStatus.SENTED.getStatus());
        event.setPublishedAt(LocalDateTime.now());
        outboxEventsRepository.save(event);
    }

    @Transactional
    public void markFailedAttempt(String eventId, String errorMessage) {
        MerchantOutboxEvent event = outboxEventsRepository
                .findById(eventId)
                .orElseThrow(() -> new BusinessException("Event not found", HttpStatus.NOT_FOUND));

        int lastAttempts = event.getAttempts();
        int maxRetries = 3;
        if (lastAttempts >= maxRetries) {
            event.setStatus(MerchantEventsOutboxStatus.PERMANENTLY_FAILED.getStatus());
            event.setFailure(errorMessage);
        } else {
            event.setAttempts(lastAttempts + 1);
            event.setStatus(MerchantEventsOutboxStatus.PENDING.getStatus());
            event.setFailure(errorMessage);
        }
        outboxEventsRepository.save(event);
    }
}
