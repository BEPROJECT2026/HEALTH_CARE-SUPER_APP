package com.healthcare.nfc.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Optional body. The server always generates the opaque token. {@code tagUid}
 * (alias {@code credentialId} from the earlier API) is stored as metadata only.
 */
public record IssueNfcCredentialRequest(
        @Size(max = 100) String label,
        @Size(max = 29) @Pattern(regexp = "^$|(?i)[0-9a-f]{2}(?:[:-]?[0-9a-f]{2}){3,9}$",
                message = "Enter a tag UID of 4 to 10 hexadecimal bytes") String tagUid,
        @Size(max = 29) @Pattern(regexp = "^$|(?i)[0-9a-f]{2}(?:[:-]?[0-9a-f]{2}){3,9}$",
                message = "Enter a tag UID of 4 to 10 hexadecimal bytes") String credentialId,
        String expiresAt) {
}
