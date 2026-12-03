package com.example.LibraryManagement.librarymanagement.Service;

import com.example.LibraryManagement.librarymanagement.Entity.MembershipPayment;
import com.example.LibraryManagement.librarymanagement.Entity.User;
import com.example.LibraryManagement.librarymanagement.Repository.MembershipPaymentRepository;
import com.example.LibraryManagement.librarymanagement.Repository.UserRepository;
import com.example.LibraryManagement.librarymanagement.exception.BadRequestException;
import com.example.LibraryManagement.librarymanagement.exception.ConflictException;
import com.example.LibraryManagement.librarymanagement.exception.ResourceNotFoundException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Monthly membership fee, paid in cash at the counter.
 *
 *  - Every student (not admins) owes library.membership.monthly-fee for each calendar month,
 *    from the month the account was created (or library.membership.start-month, whichever is later)
 *    up to and including the current month.
 *  - The librarian collects cash for one or more months: the oldest unpaid months are paid first,
 *    then (if more months are paid) the following months in advance.
 *  - A fee of 0 switches the feature off: nobody owes anything.
 */
@Service
public class MembershipService {

    /** At most this many months may be paid ahead of time in one go. */
    static final int MAX_ADVANCE_MONTHS = 12;

    private static final DateTimeFormatter LABEL = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH);

    private final long monthlyFee;
    private final YearMonth startMonth;      // null = no global start month
    private final ZoneId zone;
    private final MembershipPaymentRepository paymentRepository;
    private final UserRepository userRepository;

    public MembershipService(@Value("${library.membership.monthly-fee:0}") long monthlyFee,
                             @Value("${library.membership.start-month:}") String startMonth,
                             @Value("${library.reminders.zone:Asia/Kolkata}") String zone,
                             MembershipPaymentRepository paymentRepository,
                             UserRepository userRepository) {
        if (monthlyFee < 0) {
            throw new IllegalStateException("library.membership.monthly-fee cannot be negative");
        }
        this.monthlyFee = monthlyFee;
        this.startMonth = startMonth == null || startMonth.isBlank() ? null : YearMonth.parse(startMonth.trim());
        this.zone = ZoneId.of(zone);
        this.paymentRepository = paymentRepository;
        this.userRepository = userRepository;
    }

    /** Unpaid months up to and including {@code now}, oldest first, and what they cost. */
    public record Dues(List<YearMonth> months, long amount) {
        public static final Dues NONE = new Dues(List.of(), 0);
    }

    public long getMonthlyFee() {
        return monthlyFee;
    }

    public YearMonth currentMonth() {
        return YearMonth.now(zone);
    }

    // ---------------------------------------------------------------- calculations

    public Dues duesOf(User user) {
        return duesAsOf(user, currentMonth());
    }

    Dues duesAsOf(User user, YearMonth now) {
        if (!pays(user)) return Dues.NONE;
        Set<YearMonth> paid = paidMonths(user);
        List<YearMonth> due = new ArrayList<>();
        for (YearMonth m = billingStart(user, now); !m.isAfter(now); m = m.plusMonths(1)) {
            if (!paid.contains(m)) due.add(m);
        }
        return new Dues(due, due.size() * monthlyFee);
    }

    /** Students pay; admins (librarians) do not, and nobody pays while the fee is 0. */
    boolean pays(User user) {
        return monthlyFee > 0 && user.getRoles() != null && !user.getRoles().contains("ROLE_ADMIN");
    }

    YearMonth billingStart(User user, YearMonth now) {
        YearMonth joined = user.getCreatedAt() != null
                ? YearMonth.from(user.getCreatedAt())
                : (startMonth != null ? startMonth : now);   // accounts created before createdAt existed
        return startMonth != null && startMonth.isAfter(joined) ? startMonth : joined;
    }

    // ---------------------------------------------------------------- views

    @Transactional(readOnly = true)
    public Map<String, Object> myMembership() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        User user = userRepository.getUserByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User", "Email", email));
        return summary(user, currentMonth());
    }

    @Transactional(readOnly = true)
    public Map<String, Object> membershipOfUser(UUID userId) {
        return summary(findUser(userId), currentMonth());
    }

    Map<String, Object> summary(User user, YearMonth now) {
        List<MembershipPayment> payments = paymentRepository.findByUser_IdOrderByMonthAsc(user.getId());
        Dues dues = duesAsOf(user, now);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("monthlyFee", monthlyFee);
        body.put("paysMembership", pays(user));
        body.put("billingStartMonth", pays(user) ? billingStart(user, now).toString() : null);
        body.put("dueMonths", dues.months().stream().map(YearMonth::toString).toList());
        body.put("amountDue", dues.amount());
        body.put("paidUntil", payments.isEmpty() ? null : payments.get(payments.size() - 1).getMonth());
        body.put("payments", payments.stream().map(MembershipService::toMap).toList());
        return body;
    }

    // ---------------------------------------------------------------- collecting cash

    /**
     * Admin records a cash payment.
     *
     * @param months how many months the student pays for; null = everything that is due now
     */
    @Transactional
    public Map<String, Object> collect(UUID userId, Integer months) {
        // row lock: two admins clicking "collect" at once cannot record the same months twice
        User user = userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "Id", userId.toString()));
        if (monthlyFee == 0) {
            throw new ConflictException("Membership fees are switched off (library.membership.monthly-fee is 0).");
        }
        if (!pays(user)) {
            throw new BadRequestException("Librarians (admins) do not pay a membership fee.");
        }

        YearMonth now = currentMonth();
        Dues dues = duesAsOf(user, now);
        int count = months == null ? dues.months().size() : months;
        if (months != null && months < 1) {
            throw new BadRequestException("months must be at least 1");
        }
        if (count == 0) {
            throw new ConflictException("Nothing is due: the membership is paid up to "
                    + paidUntil(user).map(YearMonth::toString).orElse(now.toString())
                    + ". Send \"months\" to collect in advance.");
        }
        if (count > dues.months().size() + MAX_ADVANCE_MONTHS) {
            throw new BadRequestException("At most " + MAX_ADVANCE_MONTHS + " months can be paid in advance.");
        }

        List<YearMonth> toPay = new ArrayList<>(dues.months().subList(0, Math.min(count, dues.months().size())));
        // advance payment: the months after the latest month that is paid (or after this month)
        YearMonth next = paidUntil(user).filter(p -> p.isAfter(now)).orElse(now).plusMonths(1);
        while (toPay.size() < count) {
            toPay.add(next);
            next = next.plusMonths(1);
        }

        String admin = SecurityContextHolder.getContext().getAuthentication().getName();
        LocalDateTime paidAt = LocalDateTime.now(zone);
        List<MembershipPayment> payments = toPay.stream().map(m -> {
            MembershipPayment p = new MembershipPayment();
            p.setUser(user);
            p.setMonth(m.toString());
            p.setAmount(monthlyFee);
            p.setPaidAt(paidAt);
            p.setCollectedBy(admin);
            return p;
        }).toList();
        paymentRepository.saveAll(payments);

        long amount = payments.size() * monthlyFee;
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("success", true);
        body.put("message", "Cash membership fee of ₹" + amount + " recorded for " + describe(toPay) + ".");
        body.put("amountCollected", amount);
        body.put("monthsPaid", toPay.stream().map(YearMonth::toString).toList());
        body.put("collectedBy", admin);
        body.put("collectedAt", paidAt);
        body.put("paidUntil", toPay.get(toPay.size() - 1).toString());
        return body;
    }

    // ---------------------------------------------------------------- helpers

    /** "Nov 2026", "Nov 2026 - Jan 2027" or "Oct 2026, Dec 2026" for messages and SMS. */
    public static String describe(List<YearMonth> months) {
        if (months.isEmpty()) return "";
        List<YearMonth> sorted = months.stream().sorted().toList();
        YearMonth first = sorted.get(0), last = sorted.get(sorted.size() - 1);
        boolean continuous = first.plusMonths(sorted.size() - 1).equals(last);
        if (sorted.size() == 1) return first.format(LABEL);
        if (continuous) return first.format(LABEL) + " - " + last.format(LABEL);
        return String.join(", ", sorted.stream().map(m -> m.format(LABEL)).toList());
    }

    private Set<YearMonth> paidMonths(User user) {
        Set<YearMonth> paid = new HashSet<>();
        for (MembershipPayment p : paymentRepository.findByUser_IdOrderByMonthAsc(user.getId())) {
            paid.add(YearMonth.parse(p.getMonth()));
        }
        return paid;
    }

    private Optional<YearMonth> paidUntil(User user) {
        return paidMonths(user).stream().max(Comparator.naturalOrder());
    }

    private User findUser(UUID userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "Id", userId.toString()));
    }

    private static Map<String, Object> toMap(MembershipPayment p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("month", p.getMonth());
        m.put("amount", p.getAmount());
        m.put("paidAt", p.getPaidAt());
        m.put("collectedBy", p.getCollectedBy());
        return m;
    }
}
