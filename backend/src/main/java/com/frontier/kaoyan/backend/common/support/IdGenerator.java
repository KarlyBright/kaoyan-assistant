package com.frontier.kaoyan.backend.common.support;

import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class IdGenerator {

    public String nextId() {
        return UUID.randomUUID().toString();
    }
}
