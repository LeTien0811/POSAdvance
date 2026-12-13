package com.posadvance.platform.order.internal.exception;

/**
 * Thrown when a tax quote or applied tax rule is evaluated past its legal/synthetic effective end date.
 */
public class TaxQuoteExpiredException extends RuntimeException {
    public TaxQuoteExpiredException(String message) {
        super(message);
    }
}

