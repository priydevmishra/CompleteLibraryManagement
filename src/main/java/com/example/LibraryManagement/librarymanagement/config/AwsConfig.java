package com.example.LibraryManagement.librarymanagement.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.ses.SesClient;
import software.amazon.awssdk.services.sqs.SqsClient;

@Configuration
public class AwsConfig {

    // Optional. Leave AWS_ACCESS_KEY_ID / AWS_SECRET_ACCESS_KEY empty in production and let the
    // default AWS chain find credentials (IAM role on EC2/ECS, ~/.aws/credentials, env vars...).
    @Value("${aws.accessKeyId:}")
    private String accessKey;

    @Value("${aws.secretAccessKey:}")
    private String secretKey;

    @Value("${aws.region}")
    private String region;

    @Bean
    public AwsCredentialsProvider awsCredentialsProvider() {
        if (!accessKey.isBlank() && !secretKey.isBlank()) {
            return StaticCredentialsProvider.create(AwsBasicCredentials.create(accessKey, secretKey));
        }
        return DefaultCredentialsProvider.create();
    }

    // ----------------------------- S3 Sync Client -----------------------------
    @Bean
    public S3Client s3Client(AwsCredentialsProvider credentials) {
        return S3Client.builder()
                .region(Region.of(region))
                .credentialsProvider(credentials)
                .build();
    }

    // ----------------------------- SQS -----------------------------
    @Bean
    public SqsClient sqsClient(AwsCredentialsProvider credentials) {
        return SqsClient.builder()
                .region(Region.of(region))
                .credentialsProvider(credentials)
                .build();
    }

    // ----------------------------- SES -----------------------------
    @Bean
    public SesClient sesClient(AwsCredentialsProvider credentials) {
        return SesClient.builder()
                .region(Region.of(region))
                .credentialsProvider(credentials)
                .build();
    }
}
