package com.example.productcatalog.integration;

import java.util.Optional;

/** Where product images are stored. Azure Blob Storage in the 'azure' profile, in-memory locally. */
public interface ProductImageStore {

    /** Stores the image and returns its name (saved on the Product). */
    String upload(Long productId, byte[] data, String contentType);

    Optional<StoredImage> download(String name);
}
