# product-catalog-api

Not a bug demo: Products CRUD REST API (Spring Boot + JPA + Redis cache). Curl examples in `curls.md`; Bruno collection in `bruno/` (create ok, validation error, get-by-id not found).

## Stack
Spring Boot 4.1.1, Java 17, webmvc, validation, data-jpa, H2 (+h2console), cache + data-redis, actuator.

## Commands
- Run: `./mvnw spring-boot:run`
- Test: `./mvnw test` (ProductControllerValidationTest = @WebMvcTest w/ @MockitoBean; ProductCatalogApplicationTests = full @SpringBootTest)

## Config
- H2 in-mem `jdbc:h2:mem:products`; ddl-auto=update; show-sql=true; console at /h2-console.
- Redis cache: spring.cache.type=redis, TTL 60000ms, host localhost:6379. Redis is external (no docker-compose here); ask before Docker.
- Port default 8080 (curls.md uses :8080). No env vars.

- `azure` profile (`application-azure.properties`): PostgreSQL Flexible Server (passwordless, Entra token via managed identity), Blob Storage, Service Bus; cache=simple. All values from env vars set by Terraform. Azure beans gated by `app.azure.enabled=true`; default profile uses in-memory/log-only stand-ins, so tests never touch Azure.

## Endpoints
`/products` (POST, GET), `/products/{id}` (GET, DELETE), `/products/{id}/image` (PUT png/jpeg raw bytes, GET).

## Layout
`com.example.productcatalog`: `controller`, `service`, `repository`, `model` (Product), `exception` (ProductNotFoundException, GlobalExceptionHandler), `integration` (ProductImageStore, ProductEventPublisher interfaces + local impls), `azure` (Blob/Service Bus impls, ProductCreatedConsumer, AzureClientsConfig).

## Azure deploy
`infra/` Terraform (Container Apps, ACR, PostgreSQL, Storage, Service Bus, one managed identity). Walkthrough: `AZURE.md`. Plain Azure SDK (azure-sdk-bom), not Spring Cloud Azure. Image built remotely with `az acr build` (no local Docker).

## Gotchas
- `.mcp.json` configures Atlassian MCP (mcp-remote); `.claude/skills` has jira-mcp-lookup, mysql-mcp-query.
- `pr-autocheck.md` = /loop prompt to watch PR CI (`gh`, `mvn clean test`).
