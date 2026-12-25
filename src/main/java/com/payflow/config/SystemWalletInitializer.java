package com.payflow.config;

import com.payflow.entity.AccountType;
import com.payflow.entity.Wallet;
import com.payflow.repository.WalletRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ensures the singleton system funding wallet exists so simulated top-ups
 * always obey double-entry accounting invariants (debits == credits).
 */
@Component
public class SystemWalletInitializer implements ApplicationRunner {

    private final WalletRepository walletRepository;

    public SystemWalletInitializer(WalletRepository walletRepository) {
        this.walletRepository = walletRepository;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (walletRepository.findByWalletCode(Wallet.SYSTEM_FUNDING_CODE).isEmpty()) {
            Wallet systemFunding = new Wallet(
                    null,
                    Wallet.SYSTEM_FUNDING_CODE,
                    Wallet.DEFAULT_CURRENCY,
                    AccountType.SYSTEM_FUNDING
            );
            walletRepository.save(systemFunding);
        }
    }
}
