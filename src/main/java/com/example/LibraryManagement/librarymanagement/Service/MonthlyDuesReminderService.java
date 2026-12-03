package com.example.LibraryManagement.librarymanagement.Service;

import com.example.LibraryManagement.librarymanagement.Entity.Notification;
import com.example.LibraryManagement.librarymanagement.Entity.User;
import com.example.LibraryManagement.librarymanagement.Repository.NotificationRepository;
import com.example.LibraryManagement.librarymanagement.Repository.UserRepository;
import com.example.LibraryManagement.librarymanagement.util.MobileNumber;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.HtmlUtils;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Once a month (1st of the month, 10:00 IST by default) every student who owes money gets:
 *  - an email (SES, through the SQS queue),
 *  - an SMS (SMSGate),
 *  - an in-app notification,
 * with the unpaid membership fee and the outstanding fine (unpaid + still growing on overdue books).
 * Students who owe nothing, blocked students and admins get nothing.
 */
@Slf4j
@Service
public class MonthlyDuesReminderService {

    static final String EVENT_TYPE = "MONTHLY_DUES";
    static final String NOTIFICATION_TYPE = "PAYMENT_REMINDER";

    private final UserRepository userRepository;
    private final NotificationRepository notificationRepository;
    private final MembershipService membershipService;
    private final FineService fineService;
    private final EmailQueuePublisher emailQueuePublisher;
    private final SmsService smsService;
    private final String libraryName;

    public MonthlyDuesReminderService(UserRepository userRepository, NotificationRepository notificationRepository,
                                      MembershipService membershipService, FineService fineService,
                                      EmailQueuePublisher emailQueuePublisher, SmsService smsService,
                                      @Value("${library.name:City Library}") String libraryName) {
        this.userRepository = userRepository;
        this.notificationRepository = notificationRepository;
        this.membershipService = membershipService;
        this.fineService = fineService;
        this.emailQueuePublisher = emailQueuePublisher;
        this.smsService = smsService;
        this.libraryName = libraryName;
    }

    @Scheduled(cron = "${library.monthly-reminder.cron:0 0 10 1 * *}", zone = "${library.reminders.zone:Asia/Kolkata}")
    public void scheduledRun() {
        Map<String, Object> result = remindAll();
        log.info("Monthly dues reminder finished: {}", result);
    }

    /** Runs the reminder now (also used by the admin endpoint). */
    @Transactional
    @CacheEvict(value = {"notifications", "unreadCount"}, allEntries = true)
    public Map<String, Object> remindAll() {
        int checked = 0, reminded = 0, emails = 0, sms = 0, smsFailed = 0;
        long totalDue = 0;

        for (User user : userRepository.findAll()) {
            if (isAdmin(user) || user.isLocked()) continue;
            checked++;

            MembershipService.Dues fee = membershipService.duesOf(user);
            long fine = fineService.outstandingFine(user);
            if (fee.amount() + fine == 0) continue;

            reminded++;
            totalDue += fee.amount() + fine;

            notificationRepository.save(notification(user, fee, fine));
            if (emailQueuePublisher.publish(EVENT_TYPE, user.getEmail(), subject(), emailBody(user, fee, fine))) {
                emails++;
            }
            if (user.getMobileNumber() != null) {
                if (smsService.sendSms(user.getMobileNumber(), smsText(user, fee, fine)).isPresent()) {
                    sms++;
                } else {
                    smsFailed++;
                    log.warn("Monthly dues SMS not sent to {}", MobileNumber.mask(user.getMobileNumber()));
                }
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("month", membershipService.currentMonth().toString());
        result.put("studentsChecked", checked);
        result.put("studentsReminded", reminded);
        result.put("totalDue", totalDue);
        result.put("emailsQueued", emails);
        result.put("smsSent", sms);
        result.put("smsFailed", smsFailed);
        return result;
    }

    // ---------------------------------------------------------------- message texts

    String subject() {
        return libraryName + ": your dues for "
                + membershipService.currentMonth().format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH));
    }

    /** Plain ASCII ("Rs", not "₹") keeps the SMS in the cheap 160-character GSM encoding. */
    String smsText(User user, MembershipService.Dues fee, long fine) {
        StringBuilder sb = new StringBuilder(libraryName).append(": Dear ").append(firstName(user))
                .append(", you owe Rs ").append(fee.amount() + fine).append(" (");
        if (fee.amount() > 0) {
            sb.append("membership Rs ").append(fee.amount()).append(" for ")
              .append(MembershipService.describe(fee.months()));
        }
        if (fee.amount() > 0 && fine > 0) sb.append(", ");
        if (fine > 0) sb.append("fines Rs ").append(fine);
        return sb.append("). Please pay at the library counter.").toString();
    }

    String emailBody(User user, MembershipService.Dues fee, long fine) {
        StringBuilder rows = new StringBuilder();
        if (fee.amount() > 0) {
            rows.append(row("Membership fee (" + MembershipService.describe(fee.months()) + ")", fee.amount()));
        }
        if (fine > 0) {
            rows.append(row("Late-return fines", fine));
        }
        rows.append(row("<b>Total</b>", fee.amount() + fine));

        return """
                <!DOCTYPE html>
                <html lang="en"><head><meta charset="UTF-8"><title>Library dues</title></head>
                <body style="font-family:Arial, sans-serif; background:#f4f6f8; padding:20px;">
                <div style="max-width:600px; margin:0 auto; background:#ffffff; padding:20px; border-radius:10px;">
                  <h1 style="color:#0b66d1; font-size:22px; margin:0 0 15px 0;">Your library dues</h1>
                  <p>Hello %s,</p>
                  <p>This is your monthly reminder from %s. You currently owe:</p>
                  <table style="border-collapse:collapse; width:100%%;">%s</table>
                  <p>Please pay in cash at the library counter. Fines on books that are still overdue keep growing
                     until the books are returned.</p>
                  <p style="color:#6b7280; font-size:13px;">If you have already paid, please ignore this email.</p>
                </div>
                </body></html>
                """.formatted(HtmlUtils.htmlEscape(nullToEmpty(user.getName())),
                HtmlUtils.htmlEscape(libraryName), rows);
    }

    private static String row(String label, long amount) {
        return "<tr><td style=\"padding:6px; border-bottom:1px solid #e5e7eb;\">" + label
                + "</td><td style=\"padding:6px; border-bottom:1px solid #e5e7eb; text-align:right;\">₹" + amount
                + "</td></tr>";
    }

    private Notification notification(User user, MembershipService.Dues fee, long fine) {
        Notification n = new Notification();
        n.setType(NOTIFICATION_TYPE);
        n.setTitle("Library dues: ₹" + (fee.amount() + fine));
        n.setMessage(smsText(user, fee, fine).replace("Rs ", "₹"));
        n.setRead(false);
        n.setCreatedAt(LocalDateTime.now());
        n.setUser(user);
        return n;
    }

    private static boolean isAdmin(User user) {
        return user.getRoles() != null && user.getRoles().contains("ROLE_ADMIN");
    }

    private static String firstName(User user) {
        String name = nullToEmpty(user.getName()).trim();
        int space = name.indexOf(' ');
        return space > 0 ? name.substring(0, space) : (name.isEmpty() ? "member" : name);
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }
}
