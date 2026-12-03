package com.example.LibraryManagement.librarymanagement.Service;

import java.util.UUID;

import com.example.LibraryManagement.librarymanagement.Entity.IssueRecord;
import com.example.LibraryManagement.librarymanagement.Entity.User;
import com.example.LibraryManagement.librarymanagement.Repository.IssueRecordRepository;
import com.example.LibraryManagement.librarymanagement.Repository.UserRepository;
import com.example.LibraryManagement.librarymanagement.exception.ConflictException;
import com.example.LibraryManagement.librarymanagement.exception.ResourceNotFoundException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * All fine rules in one place.
 *
 *  - unpaid fine  : fine of a RETURNED book that has not been paid yet (can be collected at the counter)
 *  - running fine : fine still growing on a book that is OVERDUE and not returned yet
 *                   (it becomes an unpaid fine when the book is returned)
 *  - outstanding  : unpaid + running
 *
 * A user whose outstanding fine is MORE than library.fine.max-unpaid (default ₹500)
 * cannot borrow any book until an admin collects the fine in cash.
 */
@Service
public class FineService {

    private final long finePerDay;
    private final long maxUnpaidFine;
    private final IssueRecordRepository issueRecordRepository;
    private final UserRepository userRepository;

    public FineService(@Value("${library.late.finePerDay}") long finePerDay,
                       @Value("${library.fine.max-unpaid:500}") long maxUnpaidFine,
                       IssueRecordRepository issueRecordRepository,
                       UserRepository userRepository) {
        this.finePerDay = finePerDay;
        this.maxUnpaidFine = maxUnpaidFine;
        this.issueRecordRepository = issueRecordRepository;
        this.userRepository = userRepository;
    }

    public long getMaxUnpaidFine() {
        return maxUnpaidFine;
    }

    // ---------------------------------------------------------------- calculations

    /** Fine of a returned book that is still waiting to be paid. */
    public long unpaidFine(IssueRecord record) {
        boolean returned = Boolean.TRUE.equals(record.getIsReturn());
        return (returned && record.getFine() > 0 && !record.isPaidFine()) ? record.getFine() : 0;
    }

    /** Fine still growing on a book that is overdue and not yet returned. */
    public long runningFine(IssueRecord record) {
        boolean returned = Boolean.TRUE.equals(record.getIsReturn());
        if (returned || record.getDueDate() == null || !record.getDueDate().isBefore(LocalDate.now())) {
            return 0;
        }
        return ChronoUnit.DAYS.between(record.getDueDate(), LocalDate.now()) * finePerDay;
    }

    public long outstandingFine(User user) {
        return records(user).stream().mapToLong(r -> unpaidFine(r) + runningFine(r)).sum();
    }

    /** Called before a book is issued. */
    public void checkCanBorrow(User user) {
        long outstanding = outstandingFine(user);
        if (outstanding > maxUnpaidFine) {
            long running = records(user).stream().mapToLong(this::runningFine).sum();
            String hint = running > 0
                    ? " Please return your overdue book(s) and pay the fine at the library counter."
                    : " Please pay it at the library counter.";
            throw new ConflictException("You cannot borrow books: your fine is ₹" + outstanding
                    + ", which is more than the ₹" + maxUnpaidFine + " limit." + hint);
        }
    }

    // ---------------------------------------------------------------- views

    /** The logged-in user's own fines. */
    @Transactional(readOnly = true)
    public Map<String, Object> myFines() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        User user = userRepository.getUserByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User", "Email", email));
        return summary(user);
    }

    /** Admin: fines of any user (what to collect at the counter). */
    @Transactional(readOnly = true)
    public Map<String, Object> finesOfUser(UUID userId) {
        return summary(findUser(userId));
    }

    private Map<String, Object> summary(User user) {
        long unpaid = 0, running = 0;
        List<Map<String, Object>> items = new ArrayList<>();

        for (IssueRecord r : sorted(records(user))) {
            long u = unpaidFine(r), run = runningFine(r);
            if (u == 0 && run == 0) continue;
            unpaid += u;
            running += run;

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("issueRecordId", r.getId());
            item.put("bookTitle", r.getBook().getTitle());
            item.put("dueDate", r.getDueDate());
            item.put("returnDate", r.getReturnDate());
            item.put("amount", u > 0 ? u : run);
            // UNPAID: book returned, cash can be collected now.  RUNNING: book still out, fine keeps growing.
            item.put("type", u > 0 ? "UNPAID" : "RUNNING");
            items.add(item);
        }

        long total = unpaid + running;
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("userId", user.getId());
        body.put("name", user.getName());
        body.put("fine", total);                 // same key as before, total outstanding
        body.put("unpaidFine", unpaid);
        body.put("runningFine", running);
        body.put("limit", maxUnpaidFine);
        body.put("canBorrow", total <= maxUnpaidFine);
        body.put("items", items);
        return body;
    }

    // ---------------------------------------------------------------- admin: cash collection

    /** Admin received cash for ALL unpaid fines of this user. */
    @Transactional
    @CacheEvict(value = "issueRecordById", allEntries = true)
    public Map<String, Object> collectAll(UUID userId) {
        User user = findUser(userId);
        List<IssueRecord> unpaid = issueRecordRepository.findUnpaidFinesForUpdate(userId);
        if (unpaid.isEmpty()) {
            throw new ConflictException(noUnpaidFineMessage(user));
        }
        return markPaid(user, unpaid);
    }

    /** Admin received cash for the fine of ONE returned book. */
    @Transactional
    @CacheEvict(value = "issueRecordById", allEntries = true)
    public Map<String, Object> collectOne(Long issueRecordId) {
        IssueRecord record = issueRecordRepository.findByIdForUpdate(issueRecordId)
                .orElseThrow(() -> new ResourceNotFoundException("IssueRecord", "id", issueRecordId.toString()));
        if (!Boolean.TRUE.equals(record.getIsReturn())) {
            throw new ConflictException("This book is not returned yet. Its fine is final only after it is returned.");
        }
        if (record.isPaidFine()) {
            throw new ConflictException("This fine was already collected on " + record.getFinePaidAt()
                    + " by " + record.getFineCollectedBy() + ".");
        }
        if (record.getFine() <= 0) {
            throw new ConflictException("There is no fine on this record.");
        }
        return markPaid(record.getUser(), List.of(record));
    }

    private Map<String, Object> markPaid(User user, List<IssueRecord> records) {
        String admin = SecurityContextHolder.getContext().getAuthentication().getName();
        LocalDateTime now = LocalDateTime.now();
        long amount = 0;
        for (IssueRecord r : records) {
            amount += r.getFine();
            r.setPaidFine(true);
            r.setFinePaidAt(now);
            r.setFineCollectedBy(admin);
        }
        issueRecordRepository.saveAll(records);

        long stillRunning = records(user).stream().mapToLong(this::runningFine).sum();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("success", true);
        body.put("message", "Cash fine of ₹" + amount + " recorded as paid.");
        body.put("amountCollected", amount);
        body.put("recordsCleared", records.size());
        body.put("collectedBy", admin);
        body.put("collectedAt", now);
        body.put("remainingRunningFine", stillRunning);
        return body;
    }

    // ---------------------------------------------------------------- helpers

    private String noUnpaidFineMessage(User user) {
        long running = records(user).stream().mapToLong(this::runningFine).sum();
        return running > 0
                ? "Nothing to collect yet: the user has ₹" + running
                  + " of fine on book(s) that are still out. It can be collected after they are returned."
                : "This user has no unpaid fine.";
    }

    private User findUser(UUID userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "Id", userId.toString()));
    }

    private static Collection<IssueRecord> records(User user) {
        Set<IssueRecord> records = user.getIssueRecords();
        return records == null ? List.of() : records;
    }

    private static List<IssueRecord> sorted(Collection<IssueRecord> records) {
        List<IssueRecord> list = new ArrayList<>(records);
        list.sort(Comparator.comparing(IssueRecord::getDueDate, Comparator.nullsLast(Comparator.naturalOrder())));
        return list;
    }
}
