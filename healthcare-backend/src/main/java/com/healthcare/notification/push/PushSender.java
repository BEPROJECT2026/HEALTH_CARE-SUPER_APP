package com.healthcare.notification.push;

/** Device push adapter. Implementations must send generic text only (no clinical or location details). */
public interface PushSender {

    enum Result { SENT, INVALID_TOKEN, FAILED, DISABLED }

    boolean enabled();

    Result send(String deviceToken, String title, String body, String notificationId);
}
