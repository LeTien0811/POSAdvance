package com.posadvance.platform.finance.internal.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "monthly_tax_reports", schema = "finance_schema")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MonthlyTaxReport {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "store_id", nullable = false)
    private String storeId;

    @Column(name = "month_year", nullable = false)
    private String monthYear; // Format: YYYY-MM

    @Column(name = "total_revenue", nullable = false)
    private BigDecimal totalRevenue;

    @Column(name = "tax_amount", nullable = false)
    private BigDecimal taxAmount;

    @Column(name = "pdf_file_url")
    private String pdfFileUrl;

    @Column(name = "status", nullable = false)
    private String status; // DRAFT / FINALIZED

    public String getStoreId() {
        return this.storeId;
    }

    public void setStoreId(String storeId) {
        this.storeId = storeId;
    }

    // Compatibility getter/setter for legacy code using storeID
    public String getStoreID() {
        return this.storeId;
    }

    public void setStoreID(String storeID) {
        this.storeId = storeID;
    }
}
