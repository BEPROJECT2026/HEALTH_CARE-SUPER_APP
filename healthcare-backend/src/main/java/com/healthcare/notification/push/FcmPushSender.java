package com.healthcare.notification.push;

import com.google.firebase.FirebaseApp;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.MessagingErrorCode;
import lombok.extern.slf4j.Slf4j;

/** Firebase Cloud Messaging adapter, active only when app.push.fcm-enabled=true and Firebase Admin is initialized. */
@Slf4j
public class FcmPushSender implements PushSender {

    private final FirebaseApp app;

    public FcmPushSender(FirebaseApp app) {
        this.app = app;
    }

    @Override
    public boolean enabled() {
        return true;
    }

    @Override
    public Result send(String deviceToken, String title, String body, String notificationId) {
        Message message = Message.builder()
                .setToken(deviceToken)
                .setNotification(com.google.firebase.messaging.Notification.builder()
                        .setTitle(title).setBody(body).build())
                .putData("notificationId", notificationId)
                .build();
        try {
            FirebaseMessaging.getInstance(app).send(message);
            return Result.SENT;
        } catch (FirebaseMessagingException e) {
            MessagingErrorCode code = e.getMessagingErrorCode();
            if (code == MessagingErrorCode.UNREGISTERED || code == MessagingErrorCode.INVALID_ARGUMENT
                    || code == MessagingErrorCode.SENDER_ID_MISMATCH) {
                return Result.INVALID_TOKEN;
            }
            log.warn("FCM send failed ({})", code);
            return Result.FAILED;
        }
    }
}
