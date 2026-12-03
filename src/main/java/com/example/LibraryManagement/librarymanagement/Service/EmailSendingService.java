package com.example.LibraryManagement.librarymanagement.Service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.ses.SesClient;
import software.amazon.awssdk.services.ses.model.*;

@Service
public class EmailSendingService {

    private final SesClient sesClient;

    /** Verified SES sender address (MAIL_FROM). Empty = email sending is not configured. */
    private final String fromAddress;

    public EmailSendingService(SesClient sesClient, @Value("${library.mail.from:}") String fromAddress) {
        this.sesClient = sesClient;
        this.fromAddress = fromAddress == null ? "" : fromAddress.trim();
    }

    public void sendEmail(String to, String subject, String htmlBody) {
        if (fromAddress.isEmpty()) {
            // The workers keep the SQS message, so the email goes out once MAIL_FROM is set.
            throw new IllegalStateException("library.mail.from (MAIL_FROM) is not set: cannot send email");
        }

        Content subjectContent = Content.builder().data(subject).charset("UTF-8").build();
        Content htmlContent = Content.builder().data(htmlBody).charset("UTF-8").build();

        SendEmailRequest request = SendEmailRequest.builder()
                .destination(Destination.builder().toAddresses(to).build())
                .message(Message.builder()
                        .subject(subjectContent)
                        .body(Body.builder().html(htmlContent).build())
                        .build())
                .source(fromAddress)
                .build();

        sesClient.sendEmail(request);
    }
}
