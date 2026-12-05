package com.healthcare.pharmacy;

import com.healthcare.common.exception.ApiException;
import com.healthcare.common.exception.UnprocessableException;
import com.healthcare.pharmacy.dto.CreateOrderRequest;
import com.healthcare.pharmacy.dto.OrderResponse;
import com.healthcare.pharmacy.entity.Medicine;
import com.healthcare.pharmacy.repository.MedicineRepository;
import com.healthcare.pharmacy.service.PharmacyService;
import com.healthcare.support.PostgresIntegrationTest;
import com.healthcare.support.TestFixtures;
import com.healthcare.user.entity.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

class PharmacyIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private PharmacyService pharmacy;

    @Autowired
    private MedicineRepository medicines;

    @Autowired
    private TestFixtures fixtures;

    private static CreateOrderRequest order(Medicine m, int qty, String method) {
        return new CreateOrderRequest(List.of(new CreateOrderRequest.Item(new CreateOrderRequest.MedicineRef(String.valueOf(m.getId())),
                null, qty)), "221B Test Street, Pune", method, null);
    }

    @Test
    void serverPricesTheOrderAndAddsDeliveryFeeBelowThreshold() {
        Medicine m = fixtures.medicine(10, false, "12.50");
        TestFixtures.PatientRef p = fixtures.patient();
        OrderResponse o = pharmacy.createOrder(actor(p.userId(), Role.PATIENT), order(m, 2, "CASH_ON_DELIVERY"), null);
        assertEquals(0, new BigDecimal("25.00").compareTo(o.totalAmount()));
        assertEquals(0, new BigDecimal("4.99").compareTo(o.deliveryFee()));
        assertEquals(0, new BigDecimal("29.99").compareTo(o.finalAmount()));
        assertEquals("DUE_ON_DELIVERY", o.paymentStatus());
        assertEquals("CREATED", o.status());
        assertEquals(8, medicines.findById(m.getId()).orElseThrow().getStockQuantity());
    }

    @Test
    void unsupportedPaymentMethodsAreRefusedWithoutSideEffects() {
        Medicine m = fixtures.medicine(5, false, "40.00");
        TestFixtures.PatientRef p = fixtures.patient();
        UnprocessableException e = assertThrows(UnprocessableException.class, () ->
                pharmacy.createOrder(actor(p.userId(), Role.PATIENT), order(m, 1, "CARD"), null));
        assertEquals("PAYMENT_METHOD_UNAVAILABLE", e.getCode());
        assertEquals(5, medicines.findById(m.getId()).orElseThrow().getStockQuantity());
    }

    @Test
    void lastUnitIsSoldOnceUnderConcurrency() throws Exception {
        Medicine m = fixtures.medicine(1, false, "50.00");
        List<TestFixtures.PatientRef> patients = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            patients.add(fixtures.patient());
        }
        ExecutorService pool = Executors.newFixedThreadPool(5);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<String>> results = new ArrayList<>();
        for (TestFixtures.PatientRef p : patients) {
            results.add(pool.submit(() -> {
                go.await();
                try {
                    pharmacy.createOrder(actor(p.userId(), Role.PATIENT), order(m, 1, "COD"), null);
                    return "OK";
                } catch (ApiException e) {
                    return e.getCode();
                }
            }));
        }
        go.countDown();
        int ok = 0;
        for (Future<String> f : results) {
            String r = f.get(30, TimeUnit.SECONDS);
            if ("OK".equals(r)) ok++; else assertEquals("INSUFFICIENT_STOCK", r);
        }
        pool.shutdown();
        assertEquals(1, ok);
        assertEquals(0, medicines.findById(m.getId()).orElseThrow().getStockQuantity());
    }

    @Test
    void cancellationBeforePackingRestoresStockAndClaimsNoRefund() {
        Medicine m = fixtures.medicine(3, false, "100.00");
        TestFixtures.PatientRef p = fixtures.patient();
        var a = actor(p.userId(), Role.PATIENT);
        OrderResponse o = pharmacy.createOrder(a, order(m, 3, "COD"), null);
        assertEquals(0, medicines.findById(m.getId()).orElseThrow().getStockQuantity());
        OrderResponse cancelled = pharmacy.cancelByPatient(a, o.id());
        assertEquals("CANCELLED", cancelled.status());
        assertEquals("NOT_COLLECTED", cancelled.paymentStatus());
        assertEquals(3, medicines.findById(m.getId()).orElseThrow().getStockQuantity());
        assertThrows(ApiException.class, () -> pharmacy.cancelByPatient(a, o.id()));
    }

    @Test
    void prescriptionMedicineNeedsOwnPrescriptionRecord() {
        Medicine rx = fixtures.medicine(5, true, "80.00");
        TestFixtures.PatientRef p = fixtures.patient();
        UnprocessableException e = assertThrows(UnprocessableException.class, () ->
                pharmacy.createOrder(actor(p.userId(), Role.PATIENT), order(rx, 1, "COD"), null));
        assertEquals("PRESCRIPTION_REQUIRED", e.getCode());
        assertEquals(5, medicines.findById(rx.getId()).orElseThrow().getStockQuantity());
    }

    @Test
    void duplicateOrderRetryWithSameKeyCreatesOneOrder() {
        Medicine m = fixtures.medicine(10, false, "10.00");
        TestFixtures.PatientRef p = fixtures.patient();
        var a = actor(p.userId(), Role.PATIENT);
        OrderResponse first = pharmacy.createOrder(a, order(m, 1, "COD"), "order-key-0001");
        OrderResponse retry = pharmacy.createOrder(a, order(m, 1, "COD"), "order-key-0001");
        assertEquals(first.id(), retry.id());
        assertEquals(9, medicines.findById(m.getId()).orElseThrow().getStockQuantity());
    }
}
