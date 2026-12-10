package com.fbn.document;

import java.io.InputStream;

public interface StorageProvider {
    void put(String key, byte[] content, String contentType);
    InputStream get(String key);
    String name();
}
