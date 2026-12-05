package com.healthcare.common.storage;

import java.io.InputStream;

/**
 * Private object storage for patient documents. Implementations must never expose
 * public URLs; reads go through authorization-checked API endpoints.
 */
public interface FileStorage {

    /** Stores bytes under a new opaque key and returns it. */
    String put(byte[] content, String contentType);

    InputStream open(String key);

    void delete(String key);
}
