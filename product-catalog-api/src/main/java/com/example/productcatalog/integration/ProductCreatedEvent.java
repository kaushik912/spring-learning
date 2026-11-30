package com.example.productcatalog.integration;

import java.math.BigDecimal;

/** JSON payload of the ProductCreated message. */
public record ProductCreatedEvent(Long id, String name, BigDecimal price) {
}
