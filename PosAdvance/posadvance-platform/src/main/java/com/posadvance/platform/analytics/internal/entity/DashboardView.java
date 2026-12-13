package com.posadvance.platform.analytics.internal.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.redis.core.RedisHash;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@RedisHash(value = "Dashboard", timeToLive = 60)
public class DashboardView implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    private String merchantId;
    private String merchantName;
    private BigDecimal availableBalance;
    private Long totalTransactions;
    /** Version of the merchant/store aggregation, absent on legacy cached views. */
    private Integer aggregationVersion;
    private Instant lastUpdatedAt;
    /** Cache trust metadata only; deliberately absent from the public response. */
    @com.fasterxml.jackson.annotation.JsonIgnore
    private Integer cachePolicyVersion;
    @com.fasterxml.jackson.annotation.JsonIgnore
    private Instant sourceReadStartedAt;
}
