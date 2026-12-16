package com.internhiring.backend.service;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Component
public class EmailAsyncExecutor {

    @Async
    public void run(Runnable task) {
        task.run();
    }
}
