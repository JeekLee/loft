package com.jeeklee.archfixture.studio.infrastructure.scheduler;

public class SampleJob {
    @org.springframework.scheduling.annotation.Scheduled(fixedDelay = 1000)
    public void run() {}
}
