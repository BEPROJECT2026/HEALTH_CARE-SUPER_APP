package com.healthcare.notification.push;

/** Default adapter: push is not configured, so nothing is sent and nothing is claimed as delivered. */
public class DisabledPushSender implements PushSender {

    @Override
    public boolean enabled() {
        return false;
    }

    @Override
    public Result send(String deviceToken, String title, String body, String notificationId) {
        return Result.DISABLED;
    }
}
