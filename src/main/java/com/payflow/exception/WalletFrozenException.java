package com.payflow.exception;

public class WalletFrozenException extends RuntimeException {
    public WalletFrozenException(String walletCode) {
        super("Wallet '" + walletCode + "' is frozen and cannot perform transactions");
    }
}
