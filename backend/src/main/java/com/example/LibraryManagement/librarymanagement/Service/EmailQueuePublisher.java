package com.example.LibraryManagement.librarymanagement.Service;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Puts an email on the issue/return SQS queue. LibraryEventsQueueWorker picks it up and sends it with SES,
 * so a slow or failing email never slows down the caller.
 */
@Slf4j
@Service
public class EmailQueuePublisher {

    private final SqsClient sqsClient;
    private final ObjectMapper objectMapper;
    private final String queueUrl;

    public EmailQueuePublisher(SqsClient sqsClient, ObjectMapper objectMapper,
                               @Value("${aws.sqs.issue-return-notification-queue-url:}") String queueUrl) {
        this.sqsClient = sqsClient;
        this.objectMapper = objectMapper;
        this.queueUrl = queueUrl;
    }

    /** @return true when the message is on the queue */
    public boolean publish(String eventType, String to, String subject, String htmlBody) {
        if (queueUrl == null || queueUrl.isBlank()) {
            log.warn("Email not queued: AWS_SQS_ISSUE_RETURN_QUEUE_URL is not set");
            return false;
        }
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("eventType", eventType);
        message.put("email", to);
        message.put("subject", subject);
        message.put("body", htmlBody);
        try {
            sqsClient.sendMessage(SendMessageRequest.builder()
                    .queueUrl(queueUrl)
                    .messageBody(objectMapper.writeValueAsString(message))
                    .build());
            return true;
        } catch (Exception e) {
            log.error("Failed to queue {} email", eventType, e);
            return false;
        }
    }
}
