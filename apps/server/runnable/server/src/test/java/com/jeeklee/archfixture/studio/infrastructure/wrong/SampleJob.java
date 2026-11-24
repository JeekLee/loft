package com.jeeklee.archfixture.studio.infrastructure.wrong;

public class SampleJob {
    @org.springframework.scheduling.annotation.Scheduled(fixedDelay = 1000)
    public void run() {}
}
