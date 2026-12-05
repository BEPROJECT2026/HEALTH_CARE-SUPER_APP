package com.healthcare.pharmacy.service;

import com.healthcare.common.audit.AuditService;
import com.healthcare.common.exception.*;
import com.healthcare.common.idempotency.IdempotencyService;
import com.healthcare.common.util.Hashing;
import com.healthcare.common.util.Ids;
import com.healthcare.common.util.Texts;
import com.healthcare.config.AppProperties;
import com.healthcare.medicalrecord.entity.MedicalRecord;
import com.healthcare.medicalrecord.service.MedicalRecordService;
import com.healthcare.membership.FacilityType;
import com.healthcare.membership.MembershipService;
import com.healthcare.notification.service.NotificationService;
import com.healthcare.patient.entity.Patient;
import com.healthcare.patient.service.PatientService;
import com.healthcare.pharmacy.dto.*;
import com.healthcare.pharmacy.entity.*;
import com.healthcare.pharmacy.repository.MedicineRepository;
import com.healthcare.pharmacy.repository.PharmacyOrderRepository;
import com.healthcare.prescription.entity.Prescription;
import com.healthcare.prescription.repository.PrescriptionRepository;
import com.healthcare.security.principal.Actor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.util.*;

/**
 * Medicine catalog and orders. The server reprices every order from its catalog, reserves
 * stock with conditional updates (all-or-nothing within the transaction), checks the
 * patient's own non-archived prescription for Rx items and enforces legal transitions.
 * No payment processor, insurer, pharmacist or courier is integrated: orders never claim a
 * charge, approval, review, shipment or refund that did not happen.
 */
@Service
@RequiredArgsConstructor
public class PharmacyService {

    private static final Set<String> KNOWN_METHODS = Set.of("CARD", "UPI", "CASH_ON_DELIVERY", "INSURANCE", "COD");
    private static final Map<OrderStatus, Set<OrderStatus>> PROVIDER_TRANSITIONS = Map.of(
            OrderStatus.CREATED, EnumSet.of(OrderStatus.CONFIRMED, OrderStatus.CANCELLED),
            OrderStatus.CONFIRMED, EnumSet.of(OrderStatus.PHARMACY_PROCESSING, OrderStatus.CANCELLED),
            OrderStatus.PHARMACY_PROCESSING, EnumSet.of(OrderStatus.PACKED, OrderStatus.CANCELLED),
            OrderStatus.PACKED, EnumSet.of(OrderStatus.OUT_FOR_DELIVERY),
            OrderStatus.OUT_FOR_DELIVERY, EnumSet.of(OrderStatus.DELIVERED));

    private final MedicineRepository medicineRepository;
    private final PharmacyOrderRepository orderRepository;
    private final PrescriptionRepository prescriptionRepository;
    private final MedicalRecordService recordService;
    private final PatientService patientService;
    private final MembershipService membershipService;
    private final IdempotencyService idempotencyService;
    private final NotificationService notificationService;
    private final AuditService auditService;
    private final AppProperties properties;
    private final Clock clock;

    // ------------------------------------------------------------------ catalog

    @Transactional(readOnly = true)
    public List<MedicineResponse> medicines(String category, String query) {
        String cat = Texts.trimToNull(category);
        String q = Texts.trimToNull(query);
        return medicineRepository.findCatalog().stream()
                .filter(m -> cat == null || "ALL".equalsIgnoreCase(cat) || m.getCategory().equalsIgnoreCase(cat))
                .filter(m -> q == null || Texts.containsIgnoreCase(m.getName(), q) || Texts.containsIgnoreCase(m.getGenericName(), q)
                        || Texts.containsIgnoreCase(m.getManufacturer(), q))
                .map(PharmacyService::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public MedicineResponse medicine(String rawId) {
        return toResponse(medicineRepository.findListed(Ids.parse(rawId, "Medicine"))
                .orElseThrow(() -> new ResourceNotFoundException("Medicine not found")));
    }

    // ------------------------------------------------------------------ orders (patient)

    @Transactional(readOnly = true)
    public List<OrderResponse> myOrders(Actor actor) {
        Patient patient = patientService.requireSelf(actor);
        return orderRepository.findForPatient(patient.getId()).stream().map(PharmacyService::toResponse).toList();
    }

    @Transactional
    public OrderResponse createOrder(Actor actor, CreateOrderRequest request, String idempotencyKey) {
        Patient patient = patientService.requireSelf(actor);
        String method = request.paymentMethod().trim().toUpperCase(Locale.ROOT);
        if (!KNOWN_METHODS.contains(method)) {
            throw new BadRequestException("VALIDATION_FAILED", "Invalid request payload",
                    Map.of("paymentMethod", "Choose a supported payment method"));
        }
        if (!properties.getPharmacy().getEnabledPaymentMethods().contains(method)) {
            throw new UnprocessableException("PAYMENT_METHOD_UNAVAILABLE",
                    "Online payment and insurance billing are not available yet. Choose cash on delivery");
        }
        // Merge duplicate lines and build a stable fingerprint independent of client prices.
        TreeMap<Long, Integer> quantities = new TreeMap<>();
        for (CreateOrderRequest.Item item : request.items()) {
            String raw = item.resolvedId();
            if (raw == null) {
                throw new BadRequestException("VALIDATION_FAILED", "Invalid request payload", Map.of("items", "Each item needs a medicine"));
            }
            quantities.merge(Ids.parse(raw, "Medicine"), item.quantity(), Integer::sum);
        }
        if (quantities.values().stream().anyMatch(q -> q > 100)) {
            throw new BadRequestException("VALIDATION_FAILED", "Invalid request payload", Map.of("items", "Quantity must be at most 100"));
        }
        Long rxRecordId = Ids.parseOptional(request.prescriptionRecordId(), "Prescription record");
        String address = request.deliveryAddress().trim();
        String fingerprint = quantities + "|" + address + "|" + method + "|" + rxRecordId;

        IdempotencyService.Outcome outcome = idempotencyService.execute(actor.userId(), "PHARMACY_ORDER", idempotencyKey,
                fingerprint, () -> place(actor, patient, quantities, address, method, rxRecordId));
        return toResponse(orderRepository.findDetailed(outcome.resourceId()).orElseThrow());
    }

    private long place(Actor actor, Patient patient, SortedMap<Long, Integer> quantities, String address, String method,
                       Long rxRecordId) {
        List<Medicine> medicines = new ArrayList<>();
        for (Long id : quantities.keySet()) {
            medicines.add(medicineRepository.findListed(id).orElseThrow(() ->
                    new BadRequestException("UNKNOWN_MEDICINE", "One of the items is no longer available")));
        }
        Pharmacy pharmacy = medicines.get(0).getPharmacy();
        String currency = medicines.get(0).getCurrency();
        for (Medicine m : medicines) {
            if (!m.getPharmacy().getId().equals(pharmacy.getId())) {
                throw new UnprocessableException("MULTIPLE_PHARMACIES", "Order items from one pharmacy at a time");
            }
            if (!m.getCurrency().equals(currency)) {
                throw new UnprocessableException("MIXED_CURRENCY", "Items priced in different currencies cannot be combined");
            }
        }

        List<Medicine> rxItems = medicines.stream().filter(Medicine::isRequiresPrescription).toList();
        PharmacyOrder.ReviewStatus review = PharmacyOrder.ReviewStatus.NOT_REQUIRED;
        Long attachedRecord = null;
        if (!rxItems.isEmpty()) {
            if (rxRecordId == null) {
                throw new UnprocessableException("PRESCRIPTION_REQUIRED", "Attach one of your prescription documents for prescription medicines");
            }
            MedicalRecord record = recordService.requireOwnedPrescriptionRecord(patient.getId(), rxRecordId);
            checkPrescription(record, rxItems);
            review = PharmacyOrder.ReviewStatus.PENDING_REVIEW;
            attachedRecord = record.getId();
        }

        // Reserve stock in ascending ID order (avoids deadlocks); any shortfall rolls back all reservations.
        for (Medicine m : medicines) {
            int qty = quantities.get(m.getId());
            if (medicineRepository.reserve(m.getId(), qty) != 1) {
                throw new ConflictException("INSUFFICIENT_STOCK", "Only limited stock remains for " + m.getName()
                        + ". Update the quantity and try again");
            }
        }

        Instant now = Instant.now(clock);
        PharmacyOrder order = new PharmacyOrder();
        order.setOrderNumber(Hashing.randomReference("HC-ORD-" + Year.now(clock).getValue() + "-", 8));
        order.setPatient(patient);
        order.setPharmacy(pharmacy);
        order.setStatus(OrderStatus.CREATED);
        order.setPaymentMethod(method);
        order.setPaymentStatus(PharmacyOrder.PaymentStatus.DUE_ON_DELIVERY);
        order.setCurrency(currency);
        order.setDeliveryAddress(address);
        order.setPrescriptionRecordId(attachedRecord);
        order.setPrescriptionReviewStatus(review);
        order.setCreatedAt(now);
        order.setUpdatedAt(now);
        BigDecimal subtotal = BigDecimal.ZERO;
        for (Medicine m : medicines) {
            int qty = quantities.get(m.getId());
            BigDecimal unit = m.unitPrice().setScale(2, RoundingMode.HALF_UP);
            BigDecimal line = unit.multiply(BigDecimal.valueOf(qty)).setScale(2, RoundingMode.HALF_UP);
            PharmacyOrderItem item = new PharmacyOrderItem();
            item.setOrder(order);
            item.setMedicine(m);
            item.setMedicineName(m.getName());
            item.setUnitPrice(unit);
            item.setQuantity(qty);
            item.setLineTotal(line);
            item.setRequiresPrescription(m.isRequiresPrescription());
            order.getItems().add(item);
            subtotal = subtotal.add(line);
        }
        BigDecimal fee = deliveryFee(subtotal);
        order.setSubtotal(subtotal);
        order.setDiscountAmount(BigDecimal.ZERO.setScale(2));
        order.setDeliveryFee(fee);
        order.setFinalAmount(subtotal.add(fee));
        order.addEvent(OrderStatus.CREATED, "Order recorded. Payment is due on delivery; nothing has been charged", actor.userId(), now);
        if (review == PharmacyOrder.ReviewStatus.PENDING_REVIEW) {
            order.addEvent(OrderStatus.CREATED, "Prescription attached; awaiting pharmacist review", actor.userId(), now);
        }
        order = orderRepository.save(order);
        notificationService.notify(actor.userId(), "MedicineOrderCreated", "Order placed",
                "Order " + order.getOrderNumber() + " was sent to " + pharmacy.getName() + " and awaits confirmation.",
                "/app/pharmacy/orders", "PHARMACY_ORDER", order.getId());
        auditService.success(actor, "PHARMACY_ORDER_CREATED", "PHARMACY_ORDER", order.getId(), patient.getId());
        return order.getId();
    }

    BigDecimal deliveryFee(BigDecimal subtotal) {
        if (subtotal.signum() == 0 || subtotal.compareTo(properties.getPharmacy().getFreeDeliveryAbove()) > 0) {
            return BigDecimal.ZERO.setScale(2);
        }
        return properties.getPharmacy().getDeliveryFee().setScale(2, RoundingMode.HALF_UP);
    }

    private void checkPrescription(MedicalRecord record, List<Medicine> rxItems) {
        LocalDate today = LocalDate.now(clock.withZone(properties.zone()));
        if (record.getPrescriptionId() != null) {
            Prescription p = prescriptionRepository.findDetailed(record.getPrescriptionId())
                    .orElseThrow(() -> new UnprocessableException("PRESCRIPTION_INVALID", "The attached prescription is not valid"));
            if (p.effectiveStatus(today) != Prescription.Status.ACTIVE) {
                throw new UnprocessableException("PRESCRIPTION_EXPIRED", "The attached prescription is no longer valid");
            }
            for (Medicine m : rxItems) {
                boolean listed = p.getItems().stream().anyMatch(i -> matches(i.getMedicineName(), m));
                if (!listed) {
                    throw new UnprocessableException("PRESCRIPTION_MISMATCH",
                            m.getName() + " is not on the attached prescription");
                }
            }
        } else if (record.getRecordDate().isBefore(today.minusDays(properties.getPharmacy().getPrescriptionMaxAgeDays()))) {
            // Patient-uploaded documents cannot be matched automatically; age is checked here, content by the pharmacist.
            throw new UnprocessableException("PRESCRIPTION_EXPIRED", "The attached prescription document is too old");
        }
    }

    private static boolean matches(String prescribed, Medicine m) {
        String p = prescribed.toLowerCase(Locale.ROOT);
        return p.contains(m.getName().toLowerCase(Locale.ROOT))
                || (m.getGenericName() != null && p.contains(m.getGenericName().toLowerCase(Locale.ROOT)));
    }

    @Transactional
    public OrderResponse cancelByPatient(Actor actor, String rawId) {
        Patient patient = patientService.requireSelf(actor);
        PharmacyOrder order = orderRepository.findDetailed(Ids.parse(rawId, "Order"))
                .filter(o -> o.getPatient().getId().equals(patient.getId()))
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        if (!OrderStatus.PATIENT_CANCELLABLE.contains(order.getStatus())) {
            throw new ConflictException("INVALID_STATUS", "This order can no longer be cancelled");
        }
        cancel(order, actor, "Cancelled by patient. No payment was collected, so no refund is due");
        auditService.success(actor, "PHARMACY_ORDER_CANCELLED", "PHARMACY_ORDER", order.getId(), patient.getId());
        return toResponse(order);
    }

    // ------------------------------------------------------------------ orders (pharmacy staff)

    @Transactional(readOnly = true)
    public List<OrderResponse> pharmacyOrders(Actor actor, String rawPharmacyId) {
        long pharmacyId = Ids.parse(rawPharmacyId, "Pharmacy");
        membershipService.requireFacilityMember(actor, FacilityType.PHARMACY, pharmacyId);
        return orderRepository.findForPharmacy(pharmacyId).stream().map(PharmacyService::toResponse).toList();
    }

    @Transactional
    public OrderResponse review(Actor actor, String rawId, PrescriptionReviewRequest request) {
        PharmacyOrder order = staffOrder(actor, rawId);
        if (order.getPrescriptionReviewStatus() != PharmacyOrder.ReviewStatus.PENDING_REVIEW) {
            throw new ConflictException("INVALID_STATUS", "This order has no pending prescription review");
        }
        Instant now = Instant.now(clock);
        if ("APPROVED".equals(request.decision())) {
            order.setPrescriptionReviewStatus(PharmacyOrder.ReviewStatus.APPROVED);
            order.addEvent(order.getStatus(), "Prescription reviewed and approved by the pharmacy", actor.userId(), now);
            order.setUpdatedAt(now);
        } else {
            order.setPrescriptionReviewStatus(PharmacyOrder.ReviewStatus.REJECTED);
            cancel(order, actor, "Prescription not accepted by the pharmacy"
                    + (Texts.trimToNull(request.note()) == null ? "" : ": " + request.note().trim()));
        }
        auditService.success(actor, "PRESCRIPTION_REVIEW_" + request.decision(), "PHARMACY_ORDER", order.getId(),
                order.getPatient().getId());
        return toResponse(orderRepository.save(order));
    }

    @Transactional
    public OrderResponse advance(Actor actor, String rawId, OrderStatusRequest request) {
        PharmacyOrder order = staffOrder(actor, rawId);
        OrderStatus next = OrderStatus.valueOf(request.status());
        if (!PROVIDER_TRANSITIONS.getOrDefault(order.getStatus(), Set.of()).contains(next)) {
            throw new ConflictException("INVALID_TRANSITION", "Cannot move an order from " + order.getStatus() + " to " + next);
        }
        if (next == OrderStatus.CONFIRMED && order.getPrescriptionReviewStatus() == PharmacyOrder.ReviewStatus.PENDING_REVIEW) {
            throw new ConflictException("REVIEW_PENDING", "Review the prescription before confirming the order");
        }
        if (next == OrderStatus.CANCELLED) {
            cancel(order, actor, "Cancelled by the pharmacy" + (Texts.trimToNull(request.note()) == null ? "" : ": " + request.note().trim()));
        } else {
            Instant now = Instant.now(clock);
            order.setStatus(next);
            order.setUpdatedAt(now);
            if (next == OrderStatus.DELIVERED) {
                order.setPaymentStatus(PharmacyOrder.PaymentStatus.COLLECTED_ON_DELIVERY);
            }
            order.addEvent(next, describe(next), actor.userId(), now);
            String type = next == OrderStatus.OUT_FOR_DELIVERY ? "MedicineOrderShipped" : "MedicineOrderUpdated";
            notificationService.notify(order.getPatient().getUser().getId(), type, "Order update",
                    "Order " + order.getOrderNumber() + ": " + describe(next), "/app/pharmacy/orders", "PHARMACY_ORDER", order.getId());
        }
        auditService.success(actor, "PHARMACY_ORDER_" + next.name(), "PHARMACY_ORDER", order.getId(), order.getPatient().getId());
        return toResponse(orderRepository.save(order));
    }

    @Transactional
    public MedicineResponse updateStock(Actor actor, String rawMedicineId, StockUpdateRequest request) {
        Medicine m = medicineRepository.findById(Ids.parse(rawMedicineId, "Medicine"))
                .orElseThrow(() -> new ResourceNotFoundException("Medicine not found"));
        membershipService.requireFacilityMember(actor, FacilityType.PHARMACY, m.getPharmacy().getId());
        m.setStockQuantity(request.stockQuantity());
        m.setUpdatedAt(Instant.now(clock));
        auditService.success(actor, "MEDICINE_STOCK_UPDATED", "MEDICINE", m.getId(), null);
        return toResponse(medicineRepository.save(m));
    }

    private PharmacyOrder staffOrder(Actor actor, String rawId) {
        PharmacyOrder order = orderRepository.findDetailed(Ids.parse(rawId, "Order"))
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        membershipService.requireFacilityMember(actor, FacilityType.PHARMACY, order.getPharmacy().getId());
        return order;
    }

    private void cancel(PharmacyOrder order, Actor actor, String description) {
        Instant now = Instant.now(clock);
        for (PharmacyOrderItem item : order.getItems()) {
            medicineRepository.release(item.getMedicine().getId(), item.getQuantity());
        }
        order.setStatus(OrderStatus.CANCELLED);
        order.setPaymentStatus(PharmacyOrder.PaymentStatus.NOT_COLLECTED);
        order.setCancellationReason(description);
        order.setUpdatedAt(now);
        order.addEvent(OrderStatus.CANCELLED, description, actor.userId(), now);
        orderRepository.save(order);
        notificationService.notify(order.getPatient().getUser().getId(), "MedicineOrderCancelled", "Order cancelled",
                "Order " + order.getOrderNumber() + " was cancelled.", "/app/pharmacy/orders", "PHARMACY_ORDER", order.getId());
    }

    private static String describe(OrderStatus status) {
        return switch (status) {
            case CONFIRMED -> "Confirmed by the pharmacy";
            case PHARMACY_PROCESSING -> "Being prepared by the pharmacy";
            case PACKED -> "Packed by the pharmacy";
            case OUT_FOR_DELIVERY -> "Handed over for delivery by the pharmacy";
            case DELIVERED -> "Marked delivered by the pharmacy; payment collected on delivery";
            default -> status.name();
        };
    }

    // ------------------------------------------------------------------ mapping

    public static MedicineResponse toResponse(Medicine m) {
        return new MedicineResponse(Ids.str(m.getId()), m.getName(), m.getGenericName(), m.getManufacturer(), m.getCategory(),
                m.getPrice(), m.getDiscountPrice(), m.getCurrency(), m.getDosageForm(), m.getStrength(),
                m.getStockQuantity() > 0, m.getStockQuantity(), m.isRequiresPrescription(), m.getDescription(),
                Texts.splitLines(m.getSideEffects()), m.getImageUrl(), Ids.str(m.getPharmacy().getId()), m.getPharmacy().getName());
    }

    static OrderResponse toResponse(PharmacyOrder o) {
        List<OrderResponse.Item> items = o.getItems().stream().map(i -> {
            Medicine m = i.getMedicine();
            MedicineResponse snapshot = new MedicineResponse(Ids.str(m.getId()), i.getMedicineName(), m.getGenericName(),
                    m.getManufacturer(), m.getCategory(), i.getUnitPrice(), null, o.getCurrency(), m.getDosageForm(),
                    m.getStrength(), m.getStockQuantity() > 0, m.getStockQuantity(), i.isRequiresPrescription(),
                    m.getDescription(), Texts.splitLines(m.getSideEffects()), m.getImageUrl(),
                    Ids.str(o.getPharmacy().getId()), o.getPharmacy().getName());
            return new OrderResponse.Item(snapshot, i.getQuantity(), i.getUnitPrice(), i.getLineTotal());
        }).toList();
        return new OrderResponse(Ids.str(o.getId()), o.getOrderNumber(), Ids.str(o.getPatient().getId()),
                Ids.str(o.getPharmacy().getId()), o.getPharmacy().getName(), items, o.getSubtotal(), o.getDiscountAmount(),
                o.getDeliveryFee(), o.getFinalAmount(), o.getCurrency(), o.getDeliveryAddress(),
                o.getPrescriptionRecordId() != null, Ids.str(o.getPrescriptionRecordId()), o.getPrescriptionReviewStatus().name(),
                o.getStatus().name(), o.getPaymentMethod(), o.getPaymentStatus().name(), o.getCreatedAt().toString(), null,
                o.getEvents().stream().map(e -> new OrderResponse.TimelineEntry(e.getStatus().name(), e.getOccurredAt().toString(),
                        e.getDescription())).toList());
    }
}
