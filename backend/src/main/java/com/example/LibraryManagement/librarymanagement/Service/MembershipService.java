package com.example.LibraryManagement.librarymanagement.Service;

import com.example.LibraryManagement.librarymanagement.Entity.MembershipPayment;
import com.example.LibraryManagement.librarymanagement.Entity.User;
import com.example.LibraryManagement.librarymanagement.Repository.MembershipPaymentRepository;
import com.example.LibraryManagement.librarymanagement.Repository.UserRepository;
import com.example.LibraryManagement.librarymanagement.exception.BadRequestException;
import com.example.LibraryManagement.librarymanagement.exception.ConflictException;
import com.example.LibraryManagement.librarymanagement.exception.ResourceNotFoundException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Monthly membership fee, paid in cash at the counter.
 *
 *  - Every student (not admins) pays library.membership.monthly-fee per month, where a month is counted
 *    from the day they joined: joined 17 Jul -> 17 Jul-16 Aug, then 17 Aug-16 Sep, and so on.
 *    The fee for a period is due on its first day, so the next payment is due on the 17th.
 *  - A student who joined on the 31st pays again on the last day of shorter months (28/30), then on
 *    the 31st again: periods are always counted from the joining day, never from the previous period.
 *  - The librarian collects cash for one or more periods: the oldest unpaid ones first, then (if more are
 *    paid) the following periods in advance.
 *  - A fee of 0 switches the feature off: nobody owes anything.
 */
@Service
public class MembershipService {

    /** At most this many months may be paid ahead of time in one go. */
    static final int MAX_ADVANCE_MONTHS = 12;

    /** The joining date a librarian enters may be at most this far in the past (guards against typos). */
    static final int MAX_JOINED_DAYS_AGO = 365;

    private static final DateTimeFormatter DAY_MONTH = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);
    private static final DateTimeFormatter DAY_MONTH_YEAR = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    private final long monthlyFee;
    private final Clock clock;
    private final MembershipPaymentRepository paymentRepository;
    private final UserRepository userRepository;

    @Autowired
    public MembershipService(@Value("${library.membership.monthly-fee:0}") long monthlyFee,
                             @Value("${library.reminders.zone:Asia/Kolkata}") String zone,
                             MembershipPaymentRepository paymentRepository,
                             UserRepository userRepository) {
        this(monthlyFee, Clock.system(ZoneId.of(zone)), paymentRepository, userRepository);
    }

    /** Tests pass a fixed clock to choose what "today" is. */
    MembershipService(long monthlyFee, Clock clock,
                      MembershipPaymentRepository paymentRepository, UserRepository userRepository) {
        if (monthlyFee < 0) {
            throw new IllegalStateException("library.membership.monthly-fee cannot be negative");
        }
        this.monthlyFee = monthlyFee;
        this.clock = clock;
        this.paymentRepository = paymentRepository;
        this.userRepository = userRepository;
    }

    /** One billing month of one student, both days included. */
    public record Period(LocalDate start, LocalDate end) {
        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("start", start.toString());
            m.put("end", end.toString());
            return m;
        }
    }

    /** Unpaid periods that have started by today, oldest first, and what they cost. */
    public record Dues(List<Period> periods, long amount) {
        public static final Dues NONE = new Dues(List.of(), 0);

        /** The day the oldest unpaid period started, i.e. since when the student owes the fee. */
        public Optional<LocalDate> dueSince() {
            return periods.isEmpty() ? Optional.empty() : Optional.of(periods.get(0).start());
        }
    }

    public long getMonthlyFee() {
        return monthlyFee;
    }

    public LocalDate today() {
        return LocalDate.now(clock);
    }

    // ---------------------------------------------------------------- calculations

    public Dues duesOf(User user) {
        return duesAsOf(user, today());
    }

    Dues duesAsOf(User user, LocalDate today) {
        return duesAsOf(user, paidStarts(user), today);
    }

    private Dues duesAsOf(User user, Set<LocalDate> paid, LocalDate today) {
        if (!pays(user)) return Dues.NONE;
        LocalDate joined = joinedOn(user);
        if (joined.isAfter(today)) return Dues.NONE;
        List<Period> due = new ArrayList<>();
        for (int n = 0, current = periodIndex(joined, today); n <= current; n++) {
            Period p = period(joined, n);
            if (!paid.contains(p.start())) due.add(p);
        }
        return new Dues(due, due.size() * monthlyFee);
    }

    /** Students pay; admins (librarians) do not, and nobody pays while the fee is 0. */
    boolean pays(User user) {
        return monthlyFee > 0 && user.getRoles() != null && !user.getRoles().contains("ROLE_ADMIN");
    }

    /** The day the student's fee cycle starts from. */
    LocalDate joinedOn(User user) {
        if (user.getJoinedOn() != null) return user.getJoinedOn();
        if (user.getCreatedAt() != null) return user.getCreatedAt().toLocalDate();
        return today();   // very old accounts with no date at all start paying today
    }

    /** Period number n (0 = the first month after joining). */
    static Period period(LocalDate joined, int n) {
        return new Period(joined.plusMonths(n), joined.plusMonths(n + 1L).minusDays(1));
    }

    /** Number of the period that contains {@code day} (day must not be before {@code joined}). */
    static int periodIndex(LocalDate joined, LocalDate day) {
        int n = (int) ChronoUnit.MONTHS.between(joined, day);
        while (joined.plusMonths(n + 1L).compareTo(day) <= 0) n++;
        while (n > 0 && joined.plusMonths(n).isAfter(day)) n--;
        return n;
    }

    // ---------------------------------------------------------------- views

    @Transactional(readOnly = true)
    public Map<String, Object> myMembership() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        User user = userRepository.getUserByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User", "Email", email));
        return summary(user, today());
    }

    @Transactional(readOnly = true)
    public Map<String, Object> membershipOfUser(UUID userId) {
        return summary(findUser(userId), today());
    }

    Map<String, Object> summary(User user, LocalDate today) {
        List<MembershipPayment> payments = paymentRepository.findByUser_IdOrderByPeriodStartAsc(user.getId());
        Set<LocalDate> paid = payments.stream().map(MembershipPayment::getPeriodStart).collect(Collectors.toSet());
        boolean pays = pays(user);
        Dues dues = duesAsOf(user, paid, today);
        LocalDate joined = joinedOn(user);
        boolean started = !joined.isAfter(today);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("monthlyFee", monthlyFee);
        body.put("paysMembership", pays);
        body.put("joinedOn", pays ? joined.toString() : null);
        body.put("currentPeriod", pays && started ? period(joined, periodIndex(joined, today)).toMap() : null);
        body.put("duePeriods", dues.periods().stream().map(Period::toMap).toList());
        body.put("amountDue", dues.amount());
        body.put("dueSince", dues.dueSince().map(LocalDate::toString).orElse(null));
        body.put("daysOverdue", dues.dueSince().map(d -> ChronoUnit.DAYS.between(d, today)).orElse(0L));
        body.put("nextDueDate", pays ? nextUnpaid(joined, paid).toString() : null);
        body.put("paidUntil", payments.isEmpty() ? null : payments.get(payments.size() - 1).getPeriodEnd().toString());
        body.put("canChangeJoinedOn", pays && payments.isEmpty());
        body.put("payments", payments.stream().map(MembershipService::toMap).toList());
        return body;
    }

    /**
     * Admin dashboard: every student whose fee is unpaid today, longest-waiting first.
     * Blocked students are listed too (they still owe), with blocked = true.
     */
    @Transactional(readOnly = true)
    public Map<String, Object> pendingFees() {
        LocalDate today = today();
        List<Map<String, Object>> students = new ArrayList<>();
        long total = 0;

        if (monthlyFee > 0) {
            Map<UUID, Set<LocalDate>> paidByUser = new HashMap<>();
            for (MembershipPaymentRepository.PaidPeriod p : paymentRepository.findAllPaidPeriods()) {
                paidByUser.computeIfAbsent(p.getUserId(), k -> new HashSet<>()).add(p.getPeriodStart());
            }
            for (User user : userRepository.findAll()) {
                Dues dues = duesAsOf(user, paidByUser.getOrDefault(user.getId(), Set.of()), today);
                if (dues.amount() == 0) continue;
                LocalDate since = dues.dueSince().orElseThrow();
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("userId", user.getId());
                row.put("name", user.getName());
                row.put("email", user.getEmail());
                row.put("mobileNumber", user.getMobileNumber());
                row.put("blocked", user.isLocked());
                row.put("periodsDue", dues.periods().size());
                row.put("amountDue", dues.amount());
                row.put("dueSince", since.toString());
                row.put("daysOverdue", ChronoUnit.DAYS.between(since, today));
                students.add(row);
                total += dues.amount();
            }
            students.sort(Comparator.comparing((Map<String, Object> r) -> (String) r.get("dueSince"))
                    .thenComparing(r -> String.valueOf(r.get("name"))));
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("date", today.toString());
        body.put("monthlyFee", monthlyFee);
        body.put("count", students.size());
        body.put("totalDue", total);
        body.put("students", students);
        return body;
    }

    // ---------------------------------------------------------------- joining date

    /** Checks a joining date typed by the librarian. null = today. */
    public LocalDate validJoinedOn(LocalDate joinedOn) {
        LocalDate today = today();
        if (joinedOn == null) return today;
        if (joinedOn.isAfter(today)) {
            throw new BadRequestException("The joining date cannot be in the future.");
        }
        if (joinedOn.isBefore(today.minusDays(MAX_JOINED_DAYS_AGO))) {
            throw new BadRequestException("The joining date can be at most one year ago.");
        }
        return joinedOn;
    }

    /** Admin corrects a student's joining date. Only allowed before any fee was collected. */
    @Transactional
    @CacheEvict(value = {"userById", "userList", "searchUser", "userProfile"}, allEntries = true)
    public Map<String, Object> changeJoinedOn(UUID userId, LocalDate joinedOn) {
        if (joinedOn == null) {
            throw new BadRequestException("joinedOn is required (yyyy-MM-dd).");
        }
        User user = userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "Id", userId.toString()));
        if (user.getRoles() != null && user.getRoles().contains("ROLE_ADMIN")) {
            throw new BadRequestException("Librarians (admins) do not pay a membership fee.");
        }
        if (paymentRepository.existsByUser_Id(userId)) {
            throw new ConflictException("Fees were already collected for this student, so the joining date can no longer change.");
        }
        user.setJoinedOn(validJoinedOn(joinedOn));
        userRepository.save(user);
        return summary(user, today());
    }

    // ---------------------------------------------------------------- collecting cash

    /**
     * Admin records a cash payment.
     *
     * @param months how many monthly periods the student pays for; null = everything that is due now
     */
    @Transactional
    public Map<String, Object> collect(UUID userId, Integer months) {
        // row lock: two admins clicking "collect" at once cannot record the same period twice
        User user = userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "Id", userId.toString()));
        if (monthlyFee == 0) {
            throw new ConflictException("Membership fees are switched off (library.membership.monthly-fee is 0).");
        }
        if (!pays(user)) {
            throw new BadRequestException("Librarians (admins) do not pay a membership fee.");
        }
        if (months != null && months < 1) {
            throw new BadRequestException("months must be at least 1");
        }

        LocalDate today = today();
        LocalDate joined = joinedOn(user);
        Set<LocalDate> paid = paidStarts(user);
        Dues dues = duesAsOf(user, paid, today);
        int count = months == null ? dues.periods().size() : months;
        if (count == 0) {
            throw new ConflictException("Nothing is due: the next fee is due on " + nextUnpaid(joined, paid)
                    + ". Send \"months\" to collect in advance.");
        }
        if (count > dues.periods().size() + MAX_ADVANCE_MONTHS) {
            throw new BadRequestException("At most " + MAX_ADVANCE_MONTHS + " months can be paid in advance.");
        }

        List<Period> toPay = new ArrayList<>(dues.periods().subList(0, Math.min(count, dues.periods().size())));
        // advance payment: the periods after the latest one that is paid (or after the current one)
        int current = joined.isAfter(today) ? -1 : periodIndex(joined, today);
        int latestPaid = paid.stream().mapToInt(d -> periodIndex(joined, d)).max().orElse(-1);
        int next = Math.max(current, latestPaid) + 1;
        while (toPay.size() < count) {
            toPay.add(period(joined, next++));
        }

        String admin = SecurityContextHolder.getContext().getAuthentication().getName();
        LocalDateTime paidAt = LocalDateTime.now(clock);
        List<MembershipPayment> payments = toPay.stream().map(p -> {
            MembershipPayment payment = new MembershipPayment();
            payment.setUser(user);
            payment.setPeriodStart(p.start());
            payment.setPeriodEnd(p.end());
            payment.setAmount(monthlyFee);
            payment.setPaidAt(paidAt);
            payment.setCollectedBy(admin);
            return payment;
        }).toList();
        paymentRepository.saveAll(payments);

        long amount = payments.size() * monthlyFee;
        Set<LocalDate> nowPaid = new HashSet<>(paid);
        toPay.forEach(p -> nowPaid.add(p.start()));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("success", true);
        body.put("message", "Cash membership fee of ₹" + amount + " recorded for " + describe(toPay) + ".");
        body.put("amountCollected", amount);
        body.put("periodsPaid", toPay.stream().map(Period::toMap).toList());
        body.put("collectedBy", admin);
        body.put("collectedAt", paidAt);
        body.put("paidUntil", toPay.get(toPay.size() - 1).end().toString());
        body.put("nextDueDate", nextUnpaid(joined, nowPaid).toString());
        return body;
    }

    // ---------------------------------------------------------------- helpers

    /** "17 Jul - 16 Aug 2026" or "17 Dec 2026 - 16 Feb 2027" for messages and SMS (periods are consecutive). */
    public static String describe(List<Period> periods) {
        if (periods.isEmpty()) return "";
        LocalDate from = periods.stream().map(Period::start).min(Comparator.naturalOrder()).orElseThrow();
        LocalDate to = periods.stream().map(Period::end).max(Comparator.naturalOrder()).orElseThrow();
        String start = from.getYear() == to.getYear() ? from.format(DAY_MONTH) : from.format(DAY_MONTH_YEAR);
        return start + " - " + to.format(DAY_MONTH_YEAR);
    }

    /** Start of the first period that is not paid yet (in the past, today or in the future). */
    private static LocalDate nextUnpaid(LocalDate joined, Set<LocalDate> paid) {
        int n = 0;
        while (paid.contains(joined.plusMonths(n))) n++;
        return joined.plusMonths(n);
    }

    private Set<LocalDate> paidStarts(User user) {
        return paymentRepository.findByUser_IdOrderByPeriodStartAsc(user.getId()).stream()
                .map(MembershipPayment::getPeriodStart).collect(Collectors.toSet());
    }

    private User findUser(UUID userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "Id", userId.toString()));
    }

    private static Map<String, Object> toMap(MembershipPayment p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("periodStart", p.getPeriodStart().toString());
        m.put("periodEnd", p.getPeriodEnd().toString());
        m.put("amount", p.getAmount());
        m.put("paidAt", p.getPaidAt());
        m.put("collectedBy", p.getCollectedBy());
        return m;
    }
}
