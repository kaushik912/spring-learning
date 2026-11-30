package com.example.productcatalog.azure;

import com.azure.core.util.BinaryData;
import com.azure.messaging.servicebus.ServiceBusMessage;
import com.azure.messaging.servicebus.ServiceBusSenderClient;
import com.example.productcatalog.integration.ProductCreatedEvent;
import com.example.productcatalog.integration.ProductEventPublisher;
import com.example.productcatalog.model.Product;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Publishes ProductCreated to a Service Bus topic (Azure Service Bus Data Sender role). */
@Component
@ConditionalOnProperty(name = "app.azure.enabled", havingValue = "true")
public class ServiceBusProductEventPublisher implements ProductEventPublisher {

    private final ServiceBusSenderClient sender;

    public ServiceBusProductEventPublisher(ServiceBusSenderClient sender) {
        this.sender = sender;
    }

    @Override
    public void productCreated(Product product) {
        ProductCreatedEvent event = new ProductCreatedEvent(product.getId(), product.getName(), product.getPrice());
        ServiceBusMessage message = new ServiceBusMessage(BinaryData.fromObject(event))
                // Stable id: the topic has duplicate detection on, so a retried send isn't delivered twice.
                .setMessageId("product-created-" + product.getId())
                .setSubject("ProductCreated")
                .setContentType("application/json");
        sender.sendMessage(message);
    }
}
