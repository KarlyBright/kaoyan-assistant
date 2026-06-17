package com.frontier.kaoyan.backend.common.support;

import org.springframework.stereotype.Component;

@Component
public class ClockProvider {

    public long now() {
        return System.currentTimeMillis();
    }
}
