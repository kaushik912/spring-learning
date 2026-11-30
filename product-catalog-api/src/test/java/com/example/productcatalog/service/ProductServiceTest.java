package com.example.productcatalog.service;

import com.example.productcatalog.integration.InMemoryProductImageStore;
import com.example.productcatalog.integration.ProductEventPublisher;
import com.example.productcatalog.model.Product;
import com.example.productcatalog.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class ProductServiceTest {

    private ProductRepository repository;
    private ProductEventPublisher events;
    private ProductService service;

    @BeforeEach
    void setUp() {
        repository = mock(ProductRepository.class);
        events = mock(ProductEventPublisher.class);
        service = new ProductService(repository, new InMemoryProductImageStore(), events);
        given(repository.save(any(Product.class))).willAnswer(inv -> {
            Product p = inv.getArgument(0);
            if (p.getId() == null) p.setId(1L);
            return p;
        });
    }

    @Test
    void givenValidProduct_whenCreate_thenPublishesProductCreated() {
        // Given
        Product product = new Product("Widget", "desc", BigDecimal.TEN);

        // When
        Product saved = service.create(product);

        // Then
        verify(events).productCreated(saved);
    }

    @Test
    void givenPublisherFails_whenCreate_thenProductIsStillSaved() {
        // Given
        willThrow(new RuntimeException("bus down")).given(events).productCreated(any());

        // When
        Product saved = service.create(new Product("Widget", "desc", BigDecimal.TEN));

        // Then
        assertThat(saved.getId()).isEqualTo(1L);
    }

    @Test
    void givenUploadedImage_whenGetImage_thenReturnsSameBytesAndType() {
        // Given
        Product product = new Product("Widget", "desc", BigDecimal.TEN);
        product.setId(1L);
        given(repository.findById(1L)).willReturn(Optional.of(product));
        byte[] png = {1, 2, 3};

        // When
        service.uploadImage(1L, png, "image/png");

        // Then
        assertThat(service.getImage(1L)).hasValueSatisfying(img -> {
            assertThat(img.data()).isEqualTo(png);
            assertThat(img.contentType()).isEqualTo("image/png");
        });
    }

    @Test
    void givenNoImage_whenGetImage_thenEmpty() {
        // Given
        Product product = new Product("Widget", "desc", BigDecimal.TEN);
        product.setId(2L);
        given(repository.findById(2L)).willReturn(Optional.of(product));

        // When / Then
        assertThat(service.getImage(2L)).isEmpty();
    }
}
