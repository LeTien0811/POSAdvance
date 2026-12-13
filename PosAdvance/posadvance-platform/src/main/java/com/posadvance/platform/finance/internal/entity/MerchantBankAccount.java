package com.posadvance.platform.finance.internal.entity;

import com.posadvance.platform.finance.internal.enums.PayosStatus;
import com.posadvance.platform.finance.internal.util.EncryptedAttributeConverter;
import jakarta.persistence.*;
import lombok.*;

import java.util.UUID;

@Entity
@Table(name = "merchant_bank_accounts", schema = "finance_schema")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MerchantBankAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "store_id", nullable = false, unique = true)
    private String storeId;

    @Column(name = "bank_code", nullable = false)
    private String bankCode;

    @Column(name = "bank_account_number", nullable = false)
    private String bankAccountNumber;

    @Column(name = "bank_account_name", nullable = false)
    private String bankAccountName;

    @Column(name = "payos_client_id")
    @Convert(converter = EncryptedAttributeConverter.class)
    @com.fasterxml.jackson.annotation.JsonIgnore
    private String payosClientId;

    @Column(name = "payos_api_key")
    @Convert(converter = EncryptedAttributeConverter.class)
    @com.fasterxml.jackson.annotation.JsonIgnore
    private String payosApiKey;

    @Column(name = "payos_checksum_key")
    @Convert(converter = EncryptedAttributeConverter.class)
    @com.fasterxml.jackson.annotation.JsonIgnore
    private String payosChecksumKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    @Builder.Default
    private PayosStatus payosStatus = PayosStatus.UNLINKED;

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
