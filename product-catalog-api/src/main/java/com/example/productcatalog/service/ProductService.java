package com.example.productcatalog.service;

import com.example.productcatalog.exception.ProductNotFoundException;
import com.example.productcatalog.integration.ProductEventPublisher;
import com.example.productcatalog.integration.ProductImageStore;
import com.example.productcatalog.integration.StoredImage;
import com.example.productcatalog.model.Product;
import com.example.productcatalog.repository.ProductRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
public class ProductService {

    private static final Logger log = LoggerFactory.getLogger(ProductService.class);
    private final ProductRepository repository;
    private final ProductImageStore images;
    private final ProductEventPublisher events;

    public ProductService(ProductRepository repository, ProductImageStore images, ProductEventPublisher events) {
        this.repository = repository;
        this.images = images;
        this.events = events;
    }

    @CacheEvict(value = "products", allEntries = true)
    public Product create(Product product) {
        log.info("Creating product: {}", product.getName());
        Product saved = repository.save(product);
        try {
            events.productCreated(saved);
        } catch (RuntimeException e) {
            // Known gap: DB save + publish aren't atomic, so a failed send loses the event.
            // Production fix: transactional outbox (see ../outbox-demo).
            log.warn("ProductCreated not published for id={}: {}", saved.getId(), e.getMessage());
        }
        return saved;
    }

    @CacheEvict(value = "products", allEntries = true)
    public Product uploadImage(Long id, byte[] data, String contentType) {
        Product product = repository.findById(id)
                .orElseThrow(() -> new ProductNotFoundException(id));
        product.setImageBlobName(images.upload(id, data, contentType));
        return repository.save(product);
    }

    public Optional<StoredImage> getImage(Long id) {
        Product product = repository.findById(id)
                .orElseThrow(() -> new ProductNotFoundException(id));
        return Optional.ofNullable(product.getImageBlobName()).flatMap(images::download);
    }

    @Cacheable(value = "products")
    public List<Product> getAll() {
        log.info("Fetching all products from DB...");
        return repository.findAll();
    }

    @Cacheable(value = "products", key = "#id")
    public Product getById(Long id) {
        log.info("Fetching product {} from DB...", id);
        return repository.findById(id)
                .orElseThrow(() -> new ProductNotFoundException(id));
    }

    @CacheEvict(value = "products", allEntries = true)
    public void delete(Long id) {
        if (!repository.existsById(id)) {
            throw new ProductNotFoundException(id);
        }
        repository.deleteById(id);
    }
}