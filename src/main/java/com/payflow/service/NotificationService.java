package com.payflow.service;

import com.payflow.dto.NotificationResponse;
import com.payflow.dto.PageResponse;
import com.payflow.entity.Notification;
import com.payflow.entity.User;
import com.payflow.exception.ResourceNotFoundException;
import com.payflow.notification.TransactionCompletedEvent;
import com.payflow.repository.NotificationRepository;
import com.payflow.repository.UserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.RoundingMode;

@Service
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;

    public NotificationService(NotificationRepository notificationRepository, UserRepository userRepository) {
        this.notificationRepository = notificationRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public void recordFromEvent(TransactionCompletedEvent event) {
        String amountText = event.currency() + " " + event.amount().setScale(2, RoundingMode.HALF_EVEN).toPlainString();

        if ("TOP_UP".equals(event.transactionType())) {
            saveIdempotently(
                    event.recipientUserId(),
                    event.referenceId(),
                    "TOP_UP_CREDITED",
                    "Wallet topped up",
                    "Simulated top-up of " + amountText + " credited to " + event.recipientWalletCode() + "."
            );
            return;
        }

        if ("TRANSFER".equals(event.transactionType())) {
            saveIdempotently(
                    event.senderUserId(),
                    event.referenceId(),
                    "TRANSFER_SENT",
                    "Transfer sent",
                    "Sent " + amountText + " to " + event.recipientWalletCode() + "."
            );
            saveIdempotently(
                    event.recipientUserId(),
                    event.referenceId(),
                    "TRANSFER_RECEIVED",
                    "Transfer received",
                    "Received " + amountText + " from " + event.senderWalletCode() + "."
            );
        }
    }

    private void saveIdempotently(Long userId, String referenceId, String eventType, String title, String message) {
        if (userId == null) {
            return;
        }
        if (notificationRepository.existsByUserIdAndTransactionReferenceIdAndEventType(userId, referenceId, eventType)) {
            return;
        }
        User user = userRepository.findById(userId).orElse(null);
        if (user == null) {
            return;
        }
        try {
            notificationRepository.saveAndFlush(new Notification(user, referenceId, eventType, title, message));
        } catch (DataIntegrityViolationException ignored) {
            // Safe duplicate delivery under at-least-once Kafka semantics.
        }
    }

    @Transactional(readOnly = true)
    public PageResponse<NotificationResponse> getMyNotifications(String email, Pageable pageable) {
        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        Page<NotificationResponse> page = notificationRepository
                .findByUserIdOrderByCreatedAtDescIdDesc(user.getId(), pageable)
                .map(NotificationResponse::from);
        return PageResponse.from(page);
    }

    @Transactional
    public NotificationResponse markAsRead(String email, Long notificationId) {
        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        Notification notification = notificationRepository.findByIdAndUserId(notificationId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Notification not found: " + notificationId));
        notification.markAsRead();
        return NotificationResponse.from(notification);
    }
}
