package com.aero.media;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.net.URI;

/**
 * Configures an S3-compatible presigner pointing to Cloudflare R2 when credentials are provided.
 */
@Configuration
public class R2StorageConfig {

    @Bean
    @ConditionalOnExpression("!'${app.storage.r2-endpoint:}'.isEmpty()")
    public S3Presigner r2Presigner(
            @Value("${app.storage.r2-endpoint}") String endpoint,
            @Value("${app.storage.r2-access-key}") String accessKey,
            @Value("${app.storage.r2-secret-key}") String secretKey) {
        return S3Presigner.builder()
                .endpointOverride(URI.create(endpoint))
                .region(Region.of("auto"))
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(accessKey, secretKey)))
                .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
                .build();
    }
}
