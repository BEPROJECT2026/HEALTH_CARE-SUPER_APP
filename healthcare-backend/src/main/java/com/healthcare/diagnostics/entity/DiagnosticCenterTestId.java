package com.healthcare.diagnostics.entity;

import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class DiagnosticCenterTestId implements Serializable {
    private Long centerId;
    private Long testId;
}
