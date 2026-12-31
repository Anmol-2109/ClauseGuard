package com.contractai.document.storage;

public interface ObjectStorageService {
    void putObject(String key, byte[] content, String contentType);
    byte[] getObject(String key);
    void deleteObject(String key);
}
