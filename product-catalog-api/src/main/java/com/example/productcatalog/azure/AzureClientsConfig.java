package com.example.productcatalog.azure;

import com.azure.core.credential.TokenCredential;
import com.azure.identity.DefaultAzureCredentialBuilder;
import com.azure.messaging.servicebus.ServiceBusClientBuilder;
import com.azure.messaging.servicebus.ServiceBusProcessorClient;
import com.azure.messaging.servicebus.ServiceBusSenderClient;
import com.azure.storage.blob.BlobContainerClient;
import com.azure.storage.blob.BlobServiceClientBuilder;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Azure SDK clients. All use the same TokenCredential = the app's managed identity
 * (no connection strings, keys or passwords anywhere).
 */
@Configuration
@ConditionalOnProperty(name = "app.azure.enabled", havingValue = "true")
@EnableConfigurationProperties(AzureProperties.class)
public class AzureClientsConfig {

    @Bean
    TokenCredential azureCredential() {
        // In Azure: managed identity (AZURE_CLIENT_ID picks the user-assigned one).
        // On a laptop: falls back to your `az login` session.
        return new DefaultAzureCredentialBuilder().build();
    }

    @Bean
    BlobContainerClient productImagesContainer(TokenCredential credential, AzureProperties props) {
        return new BlobServiceClientBuilder()
                .endpoint(props.blobEndpoint())
                .credential(credential)
                .buildClient()
                .getBlobContainerClient(props.blobContainer());
    }

    @Bean(destroyMethod = "close")
    ServiceBusSenderClient productEventsSender(TokenCredential credential, AzureProperties props) {
        return new ServiceBusClientBuilder()
                .credential(props.serviceBusNamespace(), credential)
                .sender()
                .topicName(props.topic())
                .buildClient();
    }

    /** Consumes ProductCreated from the topic subscription. Started on app startup, closed on shutdown. */
    @Bean(initMethod = "start", destroyMethod = "close")
    ServiceBusProcessorClient productCreatedProcessor(TokenCredential credential,
                                                      AzureProperties props,
                                                      ProductCreatedConsumer consumer) {
        return new ServiceBusClientBuilder()
                .credential(props.serviceBusNamespace(), credential)
                .processor()
                .topicName(props.topic())
                .subscriptionName(props.subscription())
                .processMessage(consumer::onMessage)
                .processError(consumer::onError)
                .buildProcessorClient();
    }
}
