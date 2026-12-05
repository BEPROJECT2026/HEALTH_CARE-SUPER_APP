package com.healthcare.nfc.dto;

public record NfcAccessLogEntry(String id, String providerName, String facility, String accessType, boolean granted,
                                String denialCode, String reason, String timestamp) {
}
