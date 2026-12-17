-- BCR-02: allocation phải cùng merchant/customer với cả hai entry (DB-level, service đã validate)
CREATE UNIQUE INDEX IF NOT EXISTS uq_debt_entry_id_merchant_customer
  ON finance_schema.customer_debt_entries(id, merchant_id, customer_id);
ALTER TABLE finance_schema.customer_debt_allocations
  ADD CONSTRAINT fk_alloc_repayment_scope FOREIGN KEY (repayment_entry_id, merchant_id, customer_id)
  REFERENCES finance_schema.customer_debt_entries(id, merchant_id, customer_id) NOT VALID;
ALTER TABLE finance_schema.customer_debt_allocations
  ADD CONSTRAINT fk_alloc_charge_scope FOREIGN KEY (charge_entry_id, merchant_id, customer_id)
  REFERENCES finance_schema.customer_debt_entries(id, merchant_id, customer_id) NOT VALID;
