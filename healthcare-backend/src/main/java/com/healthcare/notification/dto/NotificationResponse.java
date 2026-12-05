package com.healthcare.notification.dto;

import com.healthcare.common.util.Ids;
import com.healthcare.notification.entity.Notification;

import java.time.Instant;

public record NotificationResponse(String id, String type, String title, String message, boolean read,
                                   Instant createdAt, String actionUrl) {

    public static NotificationResponse from(Notification n) {
        return new NotificationResponse(Ids.str(n.getId()), n.getType(), n.getTitle(), n.getMessage(),
                n.getReadAt() != null, n.getCreatedAt(), n.getActionUrl());
    }
}
