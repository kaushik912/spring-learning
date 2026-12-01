package com.example.productcatalog.integration;

import com.example.productcatalog.model.Product;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Local/test stand-in for Service Bus: just logs the event. */
@Component
@ConditionalOnProperty(name = "app.azure.enabled", havingValue = "false", matchIfMissing = true)
public class LoggingProductEventPublisher implements ProductEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(LoggingProductEventPublisher.class);

    @Override
    public void productCreated(Product product) {
        log.info("[local] ProductCreated id={} name={}", product.getId(), product.getName());
    }
}
