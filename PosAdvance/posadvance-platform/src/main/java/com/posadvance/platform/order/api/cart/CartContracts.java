package com.posadvance.platform.order.api.cart;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import jakarta.validation.constraints.*;
import com.posadvance.platform.catalog.api.dto.PriceQuoteResponse;

public final class CartContracts {
    private CartContracts() {}
    public record Create(@NotBlank String storeId,@NotBlank @Size(max=120) String requestKey,String customerId) {}
    public record Version(@Min(1) long expectedVersion) {}
    public record Add(@Min(1) long expectedVersion,@NotBlank @Size(max=120) String requestKey,@NotBlank String productId,@NotNull BigDecimal quantity) {}
    public record Quantity(@Min(1) long expectedVersion,@NotNull BigDecimal quantity) {}
    public record Customer(@Min(1) long expectedVersion,String customerId) {}
    public record Consume(@Min(1) long expectedVersion,@NotNull UUID preparationId) {}
    public record Line(UUID id,String productId,BigDecimal quantity,String status,long version,long quantityRevision,
                       String snapshotId,String evaluationId,PriceQuoteResponse quote,UUID configurationId) {
        public Line(UUID id,String productId,BigDecimal quantity,String status,long version,long quantityRevision,String snapshotId,String evaluationId,PriceQuoteResponse quote){this(id,productId,quantity,status,version,quantityRevision,snapshotId,evaluationId,quote,null);}
    }
    public record View(UUID id,String merchantId,String storeId,String membershipId,String membershipDomain,String creatorId,
                       String customerId,String status,long version,Instant createdAt,Instant updatedAt,Instant expiresAt,
                       UUID preparationId,UUID orderId,List<Line> lines) { public View { lines=List.copyOf(lines); } }
    public record Summary(UUID id,String storeId,String status,long version,String customerId,Instant updatedAt) {}
    public record PreparedLine(UUID lineId,String productId,BigDecimal quantity,String snapshotId,String evaluationId,
                               long quantityRevision,String quoteJson,UUID configurationId) {
        public PreparedLine(UUID lineId,String productId,BigDecimal quantity,String snapshotId,String evaluationId,long quantityRevision,String quoteJson){this(lineId,productId,quantity,snapshotId,evaluationId,quantityRevision,quoteJson,null);}
    }
    public record Preparation(UUID id,UUID cartId,long cartVersion,String currencyCode,BigDecimal total,
                              Instant preparedAt,List<PreparedLine> lines) { public Preparation { lines=List.copyOf(lines); } }
}
