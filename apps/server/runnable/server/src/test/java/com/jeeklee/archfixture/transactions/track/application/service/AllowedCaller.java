package com.jeeklee.archfixture.transactions.track.application.service;

public class AllowedCaller {
    public void call(ExampleTransactions step) {
        step.step();
    }
}
