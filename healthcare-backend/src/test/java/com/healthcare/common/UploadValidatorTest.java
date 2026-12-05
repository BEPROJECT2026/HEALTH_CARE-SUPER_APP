package com.healthcare.common;

import com.healthcare.common.exception.ApiException;
import com.healthcare.common.storage.UploadValidator;
import com.healthcare.config.AppProperties;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import static org.junit.jupiter.api.Assertions.*;

class UploadValidatorTest {

    private final UploadValidator validator = new UploadValidator(new AppProperties());

    private static MockMultipartFile file(String name, String declaredType, byte[] bytes) {
        return new MockMultipartFile("file", name, declaredType, bytes);
    }

    @Test
    void acceptsRealPdfJpegAndPngBySignature() {
        assertEquals("application/pdf", validator.validate(file("a.pdf", "application/pdf", "%PDF-1.7 x".getBytes())).contentType());
        assertEquals("image/jpeg", validator.validate(file("a.jpg", "image/jpeg", new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1})).contentType());
        assertEquals("image/png", validator.validate(file("a.png", "image/png",
                new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0})).contentType());
    }

    @Test
    void ignoresClientExtensionAndMimeType() {
        // PNG bytes uploaded as "report.pdf" are stored as PNG with a .png name.
        var v = validator.validate(file("report.pdf", "application/pdf", new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A}));
        assertEquals("image/png", v.contentType());
        assertEquals("report.png", v.safeName());
        ApiException e = assertThrows(ApiException.class, () ->
                validator.validate(file("evil.pdf", "application/pdf", "<html><script>".getBytes())));
        assertEquals("UNSUPPORTED_FILE_TYPE", e.getCode());
    }

    @Test
    void rejectsEmptyAndOversizedFiles() {
        assertThrows(ApiException.class, () -> validator.validate(file("a.pdf", "application/pdf", new byte[0])));
        byte[] big = new byte[10 * 1024 * 1024 + 1];
        big[0] = '%'; big[1] = 'P'; big[2] = 'D'; big[3] = 'F'; big[4] = '-';
        ApiException e = assertThrows(ApiException.class, () -> validator.validate(file("big.pdf", "application/pdf", big)));
        assertEquals("FILE_TOO_LARGE", e.getCode());
    }

    @Test
    void sanitizesNames() {
        var v = validator.validate(file("..\\..\\C:/tmp/<script>.pdf", "application/pdf", "%PDF-1.4".getBytes()));
        assertFalse(v.safeName().contains("/"));
        assertFalse(v.safeName().contains("\\"));
        assertFalse(v.safeName().contains("<"));
        assertTrue(v.safeName().endsWith(".pdf"));
    }
}
