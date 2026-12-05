package com.healthcare.common;

import com.healthcare.common.crypto.FieldCipher;
import com.healthcare.common.exception.ServiceUnavailableException;
import com.healthcare.config.AppProperties;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FieldCipherTest {

    private static FieldCipher cipher(String key) {
        AppProperties p = new AppProperties();
        p.getCrypto().setDataKey(key);
        return new FieldCipher(p);
    }

    @Test
    void encryptsWithRandomIvAndDecrypts() {
        FieldCipher c = cipher("AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=");
        String a = c.encrypt("POL-123456");
        String b = c.encrypt("POL-123456");
        assertNotEquals(a, b);
        assertFalse(a.contains("123456"));
        assertEquals("POL-123456", c.decrypt(a));
        assertEquals(c.blindIndex("POL-123456"), c.blindIndex("POL-123456"));
        assertEquals("legacy-plain", c.decrypt("legacy-plain"));
    }

    @Test
    void refusesToStoreWithoutAKeyAndRejectsBadKeys() {
        FieldCipher none = cipher("");
        assertFalse(none.available());
        assertThrows(ServiceUnavailableException.class, () -> none.encrypt("x"));
        assertThrows(IllegalStateException.class, () -> cipher("c2hvcnQ="));
    }
}
