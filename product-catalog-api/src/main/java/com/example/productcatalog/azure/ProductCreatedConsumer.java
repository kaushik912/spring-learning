package com.example.productcatalog.azure;

import com.azure.messaging.servicebus.ServiceBusErrorContext;
import com.azure.messaging.servicebus.ServiceBusReceivedMessageContext;
import com.example.productcatalog.integration.ProductCreatedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Handles ProductCreated messages from the topic subscription (Azure Service Bus Data Receiver role).
 *
 * Success -> message auto-completed. Exception -> message abandoned and redelivered;
 * after max delivery count (3, set in Terraform) Service Bus moves it to the dead-letter queue.
 * Demo: create a product whose name contains "poison" to see it land in the DLQ.
 */
@Component
@ConditionalOnProperty(name = "app.azure.enabled", havingValue = "true")
public class ProductCreatedConsumer {

    private static final Logger log = LoggerFactory.getLogger(ProductCreatedConsumer.class);

    public void onMessage(ServiceBusReceivedMessageContext context) {
        ProductCreatedEvent event = context.getMessage().getBody().toObject(ProductCreatedEvent.class);
        int attempt = (int) context.getMessage().getDeliveryCount() + 1;

        if (event.name() != null && event.name().toLowerCase().contains("poison")) {
            log.warn("Rejecting poison message id={} (attempt {})", event.id(), attempt);
            throw new IllegalStateException("poison message: " + event.id());
        }
        log.info("Consumed ProductCreated id={} name={} price={} (attempt {})",
                event.id(), event.name(), event.price(), attempt);
    }

    public void onError(ServiceBusErrorContext context) {
        log.error("Service Bus error on {}: {}", context.getEntityPath(), context.getException().getMessage());
    }
}
