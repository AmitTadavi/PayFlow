package com.payflow.exception;

public class InsufficientFundsException extends RuntimeException {
    public InsufficientFundsException(String walletCode) {
        super("Insufficient balance in wallet '" + walletCode + "'");
    }
}
