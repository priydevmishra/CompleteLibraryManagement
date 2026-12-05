package com.example.LibraryManagement.librarymanagement.Service;

import com.example.LibraryManagement.librarymanagement.DTO.ResponseDTO.SmsGateMessageResponse;
import com.example.LibraryManagement.librarymanagement.Entity.Notification;
import com.example.LibraryManagement.librarymanagement.Entity.User;
import com.example.LibraryManagement.librarymanagement.Repository.NotificationRepository;
import com.example.LibraryManagement.librarymanagement.Repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDate;
import java.util.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MonthlyDuesReminderServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 3);

    @Mock private UserRepository userRepository;
    @Mock private NotificationRepository notificationRepository;
    @Mock private MembershipService membershipService;
    @Mock private FineService fineService;
    @Mock private EmailQueuePublisher emailQueuePublisher;
    @Mock private SmsService smsService;

    private MonthlyDuesReminderService service;

    @BeforeEach
    void setUp() {
        service = new MonthlyDuesReminderService(userRepository, notificationRepository, membershipService,
                fineService, emailQueuePublisher, smsService, "Test Library", 3);
        when(membershipService.today()).thenReturn(TODAY);
        when(membershipService.duesOf(any())).thenReturn(MembershipService.Dues.NONE);
        when(emailQueuePublisher.publish(anyString(), anyString(), anyString(), anyString())).thenReturn(true);
        when(smsService.sendSms(anyString(), anyString()))
                .thenReturn(Optional.of(new SmsGateMessageResponse("id", "Pending", List.of())));
    }

    @Test
    void studentOwingFeeAndFineGetsEmailSmsAndNotification() {
        User asha = student("Asha Rao", "+919876543210");
        when(userRepository.findAll()).thenReturn(List.of(asha));
        when(membershipService.duesOf(asha)).thenReturn(feeDueSince(LocalDate.of(2026, 10, 17), 2));
        when(fineService.outstandingFine(asha)).thenReturn(45L);

        Map<String, Object> result = service.remindAll();

        assertThat(result).containsEntry("studentsReminded", 1).containsEntry("totalDue", 245L)
                .containsEntry("emailsQueued", 1).containsEntry("smsSent", 1);

        ArgumentCaptor<String> sms = ArgumentCaptor.forClass(String.class);
        verify(smsService).sendSms(eq("+919876543210"), sms.capture());
        assertThat(sms.getValue())
                .isEqualTo("Test Library: Dear Asha, you owe Rs 245 (fee Rs 200 for 17 Oct - 16 Dec 2026,"
                        + " fines Rs 45). Please pay at the library counter.")
                .matches("\\p{ASCII}+");          // plain GSM text: cheaper and 160 characters per SMS

        ArgumentCaptor<String> html = ArgumentCaptor.forClass(String.class);
        verify(emailQueuePublisher).publish(eq("MONTHLY_DUES"), eq("asha@test.local"),
                eq("Test Library: your library dues"), html.capture());
        assertThat(html.getValue()).contains("Hello Asha Rao", "₹200", "₹45", "₹245");

        ArgumentCaptor<Notification> n = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).save(n.capture());
        assertThat(n.getValue().getType()).isEqualTo("PAYMENT_REMINDER");
        assertThat(n.getValue().getTitle()).isEqualTo("Library dues: ₹245");
        assertThat(n.getValue().getUser()).isSameAs(asha);
    }

    @Test
    void onlyFinesStillGetsAReminder() {
        User ravi = student("Ravi", "+919811111111");
        when(userRepository.findAll()).thenReturn(List.of(ravi));
        when(fineService.outstandingFine(ravi)).thenReturn(30L);

        service.remindAll();

        verify(smsService).sendSms("+919811111111",
                "Test Library: Dear Ravi, you owe Rs 30 (fines Rs 30). Please pay at the library counter.");
    }

    @Test
    void nobodyWhoOwesNothingIsAdminOrBlockedIsContacted() {
        User paidUp = student("Paid Up", "+919822222222");
        User blocked = student("Blocked", "+919833333333");
        blocked.setLocked(true);
        User admin = student("Librarian", "+919844444444");
        admin.setRoles(Set.of("ROLE_ADMIN", "ROLE_USER"));
        when(fineService.outstandingFine(any())).thenReturn(0L);
        when(fineService.outstandingFine(blocked)).thenReturn(900L);
        when(fineService.outstandingFine(admin)).thenReturn(900L);
        when(userRepository.findAll()).thenReturn(List.of(paidUp, blocked, admin));

        Map<String, Object> result = service.remindAll();

        assertThat(result).containsEntry("studentsChecked", 1).containsEntry("studentsReminded", 0);
        verifyNoInteractions(smsService, emailQueuePublisher, notificationRepository);
    }

    @Test
    void failedSmsIsCountedAndDoesNotStopTheOthers() {
        User a = student("A", "+919800000001");
        User b = student("B", "+919800000002");
        when(userRepository.findAll()).thenReturn(List.of(a, b));
        when(fineService.outstandingFine(any())).thenReturn(10L);
        when(smsService.sendSms(eq("+919800000001"), anyString())).thenReturn(Optional.empty());

        Map<String, Object> result = service.remindAll();

        assertThat(result).containsEntry("studentsReminded", 2).containsEntry("smsSent", 1)
                .containsEntry("smsFailed", 1).containsEntry("emailsQueued", 2);
    }

    @Test
    void dailyRunRemindsOnTheDueDayThenEveryThirdDay() {
        Map<Integer, User> byDaysOverdue = new LinkedHashMap<>();
        for (int days = 0; days <= 7; days++) {
            User u = student("S" + days, "+91980000010" + days);
            when(membershipService.duesOf(u)).thenReturn(feeDueSince(TODAY.minusDays(days), 1));
            byDaysOverdue.put(days, u);
        }
        when(userRepository.findAll()).thenReturn(new ArrayList<>(byDaysOverdue.values()));
        when(fineService.outstandingFine(any())).thenReturn(0L);

        Map<String, Object> result = service.remindDueToday();

        assertThat(result).containsEntry("studentsReminded", 3).containsEntry("date", "2026-12-03");
        for (int days : List.of(0, 3, 6)) {
            verify(smsService).sendSms(eq(byDaysOverdue.get(days).getMobileNumber()), anyString());
        }
        verify(smsService, times(3)).sendSms(anyString(), anyString());
    }

    @Test
    void dailyRunSendsFineOnlyRemindersOnTheFirstOfTheMonth() {
        User ravi = student("Ravi", "+919811111111");
        when(userRepository.findAll()).thenReturn(List.of(ravi));
        when(fineService.outstandingFine(ravi)).thenReturn(30L);

        assertThat(service.remindDueToday()).containsEntry("studentsReminded", 0);   // 3 Dec

        when(membershipService.today()).thenReturn(LocalDate.of(2027, 1, 1));
        assertThat(service.remindDueToday()).containsEntry("studentsReminded", 1);
    }

    @Test
    void sendNowRemindsEveryoneWhoOwesWhateverTheDay() {
        User u = student("Meena", "+919800000009");
        when(userRepository.findAll()).thenReturn(List.of(u));
        when(membershipService.duesOf(u)).thenReturn(feeDueSince(TODAY.minusDays(1), 1));   // not a reminder day

        assertThat(service.remindDueToday()).containsEntry("studentsReminded", 0);
        assertThat(service.remindAll()).containsEntry("studentsReminded", 1);
    }

    @Test
    void reminderIntervalMustBePositive() {
        assertThatThrownBy(() -> new MonthlyDuesReminderService(userRepository, notificationRepository,
                membershipService, fineService, emailQueuePublisher, smsService, "Test Library", 0))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void emailLinksToTheDuesPageWhenAFrontendUrlIsSet() {
        assertThat(service.emailBody(student("Asha Rao", null), MembershipService.Dues.NONE, 10))
                .doesNotContain("href=");                       // no FRONTEND_URL, no link
        org.springframework.test.util.ReflectionTestUtils.setField(service, "frontendUrl", "https://app.test");
        assertThat(service.emailBody(student("Asha Rao", null), MembershipService.Dues.NONE, 10))
                .contains("href=\"https://app.test/dues\"");
    }

    @Test
    void namesAreEscapedInTheEmail() {
        User evil = student("<script>x</script>", null);
        assertThat(service.emailBody(evil, MembershipService.Dues.NONE, 10)).doesNotContain("<script>");
    }

    /** {@code count} consecutive unpaid periods of ₹100, the oldest starting on {@code since}. */
    private static MembershipService.Dues feeDueSince(LocalDate since, int count) {
        List<MembershipService.Period> periods = new ArrayList<>();
        for (int n = 0; n < count; n++) {
            periods.add(new MembershipService.Period(since.plusMonths(n), since.plusMonths(n + 1L).minusDays(1)));
        }
        return new MembershipService.Dues(periods, 100L * count);
    }

    private static User student(String name, String mobile) {
        User u = new User();
        u.setId(UUID.randomUUID());
        u.setName(name);
        u.setEmail(name.toLowerCase().split(" ")[0] + "@test.local");
        u.setMobileNumber(mobile);
        u.setRoles(Set.of("ROLE_USER"));
        return u;
    }
}
