package com.jeeklee.loft.shared.storage;

@org.springframework.context.annotation.Configuration(proxyBeanMethods = false)
class StorageBeanDependencies {
    @org.springframework.context.annotation.Bean
    StorageTransactions storageTransactions(org.springframework.transaction.PlatformTransactionManager manager) {
        var template = new org.springframework.transaction.support.TransactionTemplate(manager);
        template.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return new StorageTransactions(template);
    }

    record StorageTransactions(org.springframework.transaction.support.TransactionOperations independent) {}
}
