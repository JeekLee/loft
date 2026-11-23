package com.jeeklee.loft.shared.storage;

/** Implemented by owning BC infrastructure; any live reference prevents object deletion. */
public interface StoredObjectReferences {
    boolean inUse(String key);
}
