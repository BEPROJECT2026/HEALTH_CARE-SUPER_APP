package com.healthcare.common.storage;

import com.healthcare.common.exception.BadRequestException;
import com.healthcare.common.exception.UnprocessableException;
import com.healthcare.config.AppProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Locale;
import java.util.Map;

/**
 * Accepts only PDF, JPEG and PNG documents up to the configured size (10 MB by default).
 * The type is decided by the file signature; the client's extension and MIME type are not trusted.
 */
@Component
@RequiredArgsConstructor
public class UploadValidator {

    private final AppProperties properties;

    public record ValidatedFile(byte[] bytes, String contentType, String safeName) {
    }

    public ValidatedFile validate(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("VALIDATION_FAILED", "Invalid request payload", Map.of("file", "Attach a file"));
        }
        long max = properties.getUpload().getMaxFileBytes();
        if (file.getSize() > max) {
            throw new UnprocessableException("FILE_TOO_LARGE", "Files must be 10 MB or smaller",
                    Map.of("file", "Maximum size is " + (max / (1024 * 1024)) + " MB"));
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new BadRequestException("FILE_UNREADABLE", "The uploaded file could not be read");
        }
        if (bytes.length == 0 || bytes.length > max) {
            throw new UnprocessableException("FILE_TOO_LARGE", "Files must be 10 MB or smaller");
        }
        String detected = detect(bytes);
        if (detected == null) {
            throw new UnprocessableException("UNSUPPORTED_FILE_TYPE", "Only PDF, JPG and PNG files are accepted",
                    Map.of("file", "The file content is not a PDF, JPG or PNG"));
        }
        return new ValidatedFile(bytes, detected, safeName(file.getOriginalFilename(), detected));
    }

    static String detect(byte[] b) {
        if (b.length >= 5 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F' && b[4] == '-') {
            return "application/pdf";
        }
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G'
                && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A) {
            return "image/png";
        }
        return null;
    }

    /** Strips paths and control/special characters, keeps a short base name and forces a matching extension. */
    static String safeName(String original, String contentType) {
        String name = original == null ? "" : original;
        name = name.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1);
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        base = base.replaceAll("[^A-Za-z0-9 ._-]", "_").replaceAll("\\s+", " ").trim();
        if (base.isEmpty() || base.chars().allMatch(c -> c == '.' || c == '_')) {
            base = "document";
        }
        if (base.length() > 100) {
            base = base.substring(0, 100);
        }
        String ext = switch (contentType) {
            case "application/pdf" -> "pdf";
            case "image/jpeg" -> "jpg";
            default -> "png";
        };
        return base + "." + ext.toLowerCase(Locale.ROOT);
    }
}
