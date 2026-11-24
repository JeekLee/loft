package com.jeeklee.archfixture.studio.infrastructure.wrong;

public class SampleTransactionalListener {
    @org.springframework.transaction.event.TransactionalEventListener
    public void listen(String event) {}
}
