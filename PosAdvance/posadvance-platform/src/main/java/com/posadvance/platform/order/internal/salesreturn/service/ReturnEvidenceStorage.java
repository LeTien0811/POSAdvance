package com.posadvance.platform.order.internal.salesreturn.service;

/** Private blob boundary; implementations must never accept a client path/URL. */
public interface ReturnEvidenceStorage {
    record Stored(String key, byte[] bytes, String sha256) { }
    Stored put(byte[] upload);
    byte[] read(String key);
    void discardNew(String key);
}
