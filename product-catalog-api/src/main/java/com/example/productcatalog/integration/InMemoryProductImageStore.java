package com.example.productcatalog.integration;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Local/test stand-in for Blob Storage. */
@Component
@ConditionalOnProperty(name = "app.azure.enabled", havingValue = "false", matchIfMissing = true)
public class InMemoryProductImageStore implements ProductImageStore {

    private final Map<String, StoredImage> images = new ConcurrentHashMap<>();

    @Override
    public String upload(Long productId, byte[] data, String contentType) {
        String name = "products/" + productId + "/" + UUID.randomUUID();
        images.put(name, new StoredImage(data, contentType));
        return name;
    }

    @Override
    public Optional<StoredImage> download(String name) {
        return Optional.ofNullable(images.get(name));
    }
}
