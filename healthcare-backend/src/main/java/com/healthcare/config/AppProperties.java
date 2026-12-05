package com.healthcare.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/** Environment-driven application settings. See .env.example and docs/backend-decisions.md. */
@Getter
@Setter
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    /** IANA zone used to interpret client-local dates/times (appointments, bookings). */
    private String timezone = "Asia/Kolkata";

    private Cors cors = new Cors();
    private Security security = new Security();
    private Storage storage = new Storage();
    private Upload upload = new Upload();
    private Appointments appointments = new Appointments();
    private Nfc nfc = new Nfc();
    private Pharmacy pharmacy = new Pharmacy();
    private Emergency emergency = new Emergency();
    private Push push = new Push();
    private Crypto crypto = new Crypto();
    private Outbox outbox = new Outbox();

    public ZoneId zone() {
        return ZoneId.of(timezone);
    }

    @Getter
    @Setter
    public static class Cors {
        /** Exact origins (scheme://host:port). Wildcards are rejected at startup. */
        private List<String> allowedOrigins = new ArrayList<>(List.of("http://localhost:5173", "http://127.0.0.1:5173"));
    }

    @Getter
    @Setter
    public static class Security {
        /** Firebase UIDs that receive ADMIN when their local account is first created. Operator-controlled. */
        private List<String> bootstrapAdminUids = new ArrayList<>();
        /** Check Firebase revocation on every request (one extra Firebase call). */
        private boolean checkRevoked = true;
    }

    @Getter
    @Setter
    public static class Storage {
        /** "local" is the only adapter shipped. Others can implement FileStorage. */
        private String provider = "local";
        /** Private directory outside any web root. */
        private String localPath = "./data/private-files";
    }

    @Getter
    @Setter
    public static class Upload {
        private long maxFileBytes = 10L * 1024 * 1024;
        private int maxInsuranceDocuments = 10;
    }

    @Getter
    @Setter
    public static class Appointments {
        private int bookingHorizonDays = 90;
        private int slotPreviewDays = 7;
        private String defaultCurrency = "INR";
    }

    @Getter
    @Setter
    public static class Nfc {
        private int standardGrantMinutes = 5;
        private int emergencyGrantMinutes = 15;
        private int emergencyReasonMinLength = 10;
    }

    @Getter
    @Setter
    public static class Pharmacy {
        private BigDecimal deliveryFee = new BigDecimal("4.99");
        /** Orders strictly above this subtotal ship without the delivery fee. */
        private BigDecimal freeDeliveryAbove = new BigDecimal("30.00");
        /** Methods accepted without a payment processor. CARD/UPI/INSURANCE need a real adapter. */
        private List<String> enabledPaymentMethods = new ArrayList<>(List.of("CASH_ON_DELIVERY", "COD"));
        private int prescriptionMaxAgeDays = 180;
    }

    @Getter
    @Setter
    public static class Emergency {
        /** GPS fixes older than this are rejected. */
        private int maxLocationAgeSeconds = 120;
        private String directCallNumber = "112";
    }

    @Getter
    @Setter
    public static class Push {
        /** FCM is disabled unless explicitly enabled and Firebase Admin credentials are present. */
        private boolean fcmEnabled = false;
    }

    @Getter
    @Setter
    public static class Crypto {
        /** Base64 32-byte key for AES-GCM field encryption of insurance identifiers. */
        private String dataKey = "";
    }

    @Getter
    @Setter
    public static class Outbox {
        private long pollIntervalMs = 15000;
        private int maxAttempts = 5;
    }
}
