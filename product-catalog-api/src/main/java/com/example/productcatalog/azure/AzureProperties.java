package com.example.productcatalog.azure;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Bound from app.azure.* (env vars like APP_AZURE_BLOB_ENDPOINT work via relaxed binding).
 * Auth needs no property: DefaultAzureCredential reads AZURE_CLIENT_ID to pick the managed identity.
 */
@ConfigurationProperties("app.azure")
public record AzureProperties(
        boolean enabled,
        String blobEndpoint,          // https://<account>.blob.core.windows.net
        String blobContainer,         // product-images
        String serviceBusNamespace,   // <namespace>.servicebus.windows.net
        String topic,                 // product-events
        String subscription           // audit
) {
}
