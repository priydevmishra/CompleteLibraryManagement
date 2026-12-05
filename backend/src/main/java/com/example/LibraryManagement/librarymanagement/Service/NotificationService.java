package com.example.LibraryManagement.librarymanagement.Service;

import com.example.LibraryManagement.librarymanagement.DTO.NotificationDTO;
import com.example.LibraryManagement.librarymanagement.Entity.IssueRecord;
import com.example.LibraryManagement.librarymanagement.Entity.Notification;
import com.example.LibraryManagement.librarymanagement.Entity.User;
import com.example.LibraryManagement.librarymanagement.Repository.IssueRecordRepository;
import com.example.LibraryManagement.librarymanagement.Repository.NotificationRepository;
import com.example.LibraryManagement.librarymanagement.Repository.UserRepository;
import com.example.LibraryManagement.librarymanagement.exception.ResourceNotFoundException;
import org.modelmapper.ModelMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class NotificationService {

    @Autowired
    private IssueRecordRepository issueRecordRepository;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ModelMapper modelMapper;

    public IssueRecord getIssueRecord(Long id) {
        return issueRecordRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("IssueRecord", "Id", id.toString()));
    }

    @CacheEvict(value = {"notifications", "unreadCount"}, allEntries = true)
    public void createReturnReminder(IssueRecord issueRecord) {

        Notification notification = new Notification();
        notification.setType("BOOK_RETURN_REMINDER");
        notification.setTitle("Return Date Tomorrow");

        String msg = "Dear " + issueRecord.getUser().getName()
                + ", your book '" + issueRecord.getBook().getTitle()
                + "' is due tomorrow. Please return it on time.";

        notification.setMessage(msg);
        notification.setRead(false);
        notification.setCreatedAt(LocalDateTime.now());
        notification.setIssueRecordId(issueRecord.getId());
        notification.setBookId(issueRecord.getBook().getId());
        notification.setUser(issueRecord.getUser());

        notificationRepository.save(notification);
    }

    @CacheEvict(value = {"notifications", "unreadCount"}, allEntries = true)
    // Runs automatically every day (library.reminders.cron) and can also be triggered by an admin.
    // NOTE: if you run several app instances, add ShedLock so only one of them sends reminders.
    @Scheduled(cron = "${library.reminders.cron}", zone = "${library.reminders.zone}")
    @Transactional
    public void sendBulkReminders() {
        LocalDate tomorrow = LocalDate.now().plusDays(1);
        // only books that are still out (already returned ones need no reminder)
        List<IssueRecord> records = issueRecordRepository.findAllByDueDateAndIsReturnFalse(tomorrow);
        for (IssueRecord record : records) {
            this.createReturnReminder(record);
        }
    }

    @CacheEvict(value = {"notifications", "unreadCount"}, allEntries = true)
    public Map<String,Object> send(String email, String message, String type, String title){
        User user = userRepository.getUserByEmail(email).orElseThrow(()-> new ResourceNotFoundException("User","email",email));

        Notification notification = new Notification();
        notification.setType(type);
        notification.setTitle(title);
        notification.setMessage(message);
        notification.setRead(false);
        notification.setCreatedAt(LocalDateTime.now());
        notification.setUser(user);
        try{
            notificationRepository.save(notification);
            return Map.of("message","The message successfully sent","success",true);
        }
        catch (Exception e){
            return Map.of("message",e.getMessage(),"success",false);
        }
    }

    @Cacheable(value = "notifications",
            key = "T(org.springframework.security.core.context.SecurityContextHolder).getContext().authentication.name")
    public List<NotificationDTO> getNotifications(){
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        User user = userRepository.getUserByEmail(email).orElseThrow(()-> new ResourceNotFoundException("User","Email",email));
        List<Notification> notifications = notificationRepository.findByUserOrderByCreatedAtDesc(user); // List keeps newest-first order
        return notifications.stream().map(notification -> modelMapper.map(notification,NotificationDTO.class)).collect(Collectors.toList());
    }

    @CacheEvict(value = {"notifications", "unreadCount"}, allEntries = true)
    public Map<String, Object> tickNotificationRead(Long notificationId) {

        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        User user = userRepository.getUserByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User", "Email", email));

        Notification notification = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new ResourceNotFoundException("Notification", "Id", notificationId.toString()));

        if (!notification.getUser().getId().equals(user.getId())) {
            throw new AccessDeniedException("You cannot read someone else's notification.");
        }

        notification.setRead(true);
        notificationRepository.save(notification);

        return Map.of(
                "success", true,
                "message", "Notification marked as read"
        );
    }

    @CacheEvict(value = {"notifications", "unreadCount"}, allEntries = true)
    @Transactional // required: markAllRead is an @Modifying query
    public Map<String, Object> tickAllNotificationRead(){
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        User user = userRepository.getUserByEmail(email).orElseThrow(()-> new ResourceNotFoundException("User","Email",email));

        try{
            notificationRepository.markAllRead(user);
            return Map.of("message","Notifications read Successfully", "success",true);
        }
        catch(Exception e){
            return Map.of("message",e.getMessage(), "success",false);
        }
    }

    @CacheEvict(value = {"notifications", "unreadCount"}, allEntries = true)
    public Map<String, Object> deleteNotification(Long notificationId) {

        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        User user = userRepository.getUserByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User", "Email", email));

        Notification notification = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new ResourceNotFoundException("Notification", "Id", notificationId.toString()));

        if (!notification.getUser().getId().equals(user.getId())) {
            throw new AccessDeniedException("You cannot delete another user's notification.");
        }

        if (!notification.isRead()) {
            return Map.of(
                    "success", false,
                    "message", "Notification unread hai. Pehle read karo phir delete allowed hoga."
            );
        }

        notificationRepository.delete(notification);
        return Map.of(
                "success", true,
                "message", "Notification deleted successfully"
        );
    }

    @CacheEvict(value = {"notifications", "unreadCount"}, allEntries = true)
    @Transactional // required: deleteAllByUser is an @Modifying query
    public Map<String, Object> deleteAllNotifications() {

        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        User user = userRepository.getUserByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User", "Email", email));

        long unreadCount = notificationRepository.countByUserAndIsReadFalse(user);

        if (unreadCount > 0) {
            return Map.of(
                    "success", false,
                    "message", "Kuch notifications unread hain. Pehle sab read karo, tab bulk delete allowed hoga."
            );
        }

        try {
            notificationRepository.deleteAllByUser(user);
            return Map.of(
                    "success", true,
                    "message", "All notifications deleted successfully."
            );
        } catch (Exception e) {
            return Map.of(
                    "success", false,
                    "message", e.getMessage()
            );
        }
    }

    @Cacheable(
            value = "unreadCount",
            key = "T(org.springframework.security.core.context.SecurityContextHolder).getContext().authentication.name"
    )
    public long getUnreadNotificationCount(){
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        User user = userRepository.getUserByEmail(email).orElseThrow(()-> new ResourceNotFoundException("User","Email",email));

        return notificationRepository.countByUserAndIsReadFalse(user);
    }
    // publishEvent (POST /notifications/sqs) was removed: it let an admin push arbitrary
    // messages into the OTP email queue.
}
