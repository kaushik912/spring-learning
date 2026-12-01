package com.example.productcatalog.integration;

import com.example.productcatalog.model.Product;

/** Publishes domain events. Azure Service Bus topic in the 'azure' profile, log-only locally. */
public interface ProductEventPublisher {

    void productCreated(Product product);
}
