package com.payflow.ratelimit;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "payflow.rate-limit")
public class RateLimitProperties {

    private boolean enabled = true;
    private boolean redisEnabled = true;
    private int windowSeconds = 60;
    private long authLimit = 10;
    private long topUpLimit = 20;
    private long transferLimit = 20;
    private boolean failOpen = true;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isRedisEnabled() {
        return redisEnabled;
    }

    public void setRedisEnabled(boolean redisEnabled) {
        this.redisEnabled = redisEnabled;
    }

    public int getWindowSeconds() {
        return windowSeconds;
    }

    public void setWindowSeconds(int windowSeconds) {
        this.windowSeconds = windowSeconds;
    }

    public long getAuthLimit() {
        return authLimit;
    }

    public void setAuthLimit(long authLimit) {
        this.authLimit = authLimit;
    }

    public long getTopUpLimit() {
        return topUpLimit;
    }

    public void setTopUpLimit(long topUpLimit) {
        this.topUpLimit = topUpLimit;
    }

    public long getTransferLimit() {
        return transferLimit;
    }

    public void setTransferLimit(long transferLimit) {
        this.transferLimit = transferLimit;
    }

    public boolean isFailOpen() {
        return failOpen;
    }

    public void setFailOpen(boolean failOpen) {
        this.failOpen = failOpen;
    }
}
