package com.example.productcatalog.azure;

import com.azure.core.util.BinaryData;
import com.azure.core.util.Context;
import com.azure.storage.blob.BlobClient;
import com.azure.storage.blob.BlobContainerClient;
import com.azure.storage.blob.models.BlobHttpHeaders;
import com.azure.storage.blob.options.BlobParallelUploadOptions;
import com.example.productcatalog.integration.ProductImageStore;
import com.example.productcatalog.integration.StoredImage;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/** Product images in Azure Blob Storage, accessed with the managed identity (Storage Blob Data Contributor). */
@Component
@ConditionalOnProperty(name = "app.azure.enabled", havingValue = "true")
public class BlobProductImageStore implements ProductImageStore {

    private final BlobContainerClient container;

    public BlobProductImageStore(BlobContainerClient container) {
        this.container = container;
    }

    @Override
    public String upload(Long productId, byte[] data, String contentType) {
        // New name per upload: old image stays until cleaned up, no partial overwrite on failure.
        String name = "products/" + productId + "/" + UUID.randomUUID();
        BlobParallelUploadOptions options = new BlobParallelUploadOptions(BinaryData.fromBytes(data))
                .setHeaders(new BlobHttpHeaders().setContentType(contentType));
        container.getBlobClient(name).uploadWithResponse(options, null, Context.NONE);
        return name;
    }

    @Override
    public Optional<StoredImage> download(String name) {
        BlobClient blob = container.getBlobClient(name);
        if (!blob.exists()) {
            return Optional.empty();
        }
        return Optional.of(new StoredImage(
                blob.downloadContent().toBytes(),
                blob.getProperties().getContentType()));
    }
}
