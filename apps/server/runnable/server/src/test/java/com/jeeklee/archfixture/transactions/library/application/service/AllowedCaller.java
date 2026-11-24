package com.jeeklee.archfixture.transactions.library.application.service;

public class AllowedCaller {
    public void call(ExampleTransactions step) {
        step.step();
    }
}
