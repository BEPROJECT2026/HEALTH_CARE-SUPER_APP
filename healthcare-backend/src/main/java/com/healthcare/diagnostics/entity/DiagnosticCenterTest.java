package com.healthcare.diagnostics.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/** A test offered by a center, with the center's price. */
@Entity
@Table(name = "diagnostic_center_tests")
@IdClass(DiagnosticCenterTestId.class)
@Getter
@Setter
@NoArgsConstructor
public class DiagnosticCenterTest {

    @Id
    @Column(name = "center_id")
    private Long centerId;

    @Id
    @Column(name = "test_id")
    private Long testId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "test_id", insertable = false, updatable = false)
    private DiagnosticTest test;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal price;

    @Column(name = "discounted_price", precision = 10, scale = 2)
    private BigDecimal discountedPrice;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "home_collection_available", nullable = false)
    private boolean homeCollectionAvailable;

    @Column(nullable = false)
    private boolean active = true;

    public BigDecimal effectivePrice() {
        return discountedPrice != null ? discountedPrice : price;
    }
}
