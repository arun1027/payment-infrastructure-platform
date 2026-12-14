package com.payflow.payment_service.common;

public class LedgerException extends RuntimeException {
    private final String code;

    public LedgerException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() { return code; }
}
