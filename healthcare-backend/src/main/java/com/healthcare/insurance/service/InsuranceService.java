package com.healthcare.insurance.service;

import com.healthcare.common.audit.AuditService;
import com.healthcare.common.crypto.FieldCipher;
import com.healthcare.common.exception.*;
import com.healthcare.common.storage.FileStorage;
import com.healthcare.common.storage.UploadValidator;
import com.healthcare.common.time.SlotTimes;
import com.healthcare.common.util.Hashing;
import com.healthcare.common.util.Ids;
import com.healthcare.common.util.Masking;
import com.healthcare.common.util.Texts;
import com.healthcare.config.AppProperties;
import com.healthcare.insurance.dto.*;
import com.healthcare.insurance.entity.*;
import com.healthcare.insurance.repository.InsuranceClaimRepository;
import com.healthcare.insurance.repository.InsuranceDocumentRepository;
import com.healthcare.insurance.repository.InsurancePolicyRepository;
import com.healthcare.nfc.dto.PatientSummaryResponse;
import com.healthcare.notification.service.NotificationService;
import com.healthcare.patient.entity.Patient;
import com.healthcare.patient.service.PatientService;
import com.healthcare.security.principal.Actor;
import com.healthcare.user.entity.Role;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Account-owned insurance policies, claims and documents. Only the owning patient manages
 * them. Claim decisions after submission are an internal administrative workflow; no
 * insurer is contacted and nothing here represents insurer verification or settlement.
 */
@Service
@RequiredArgsConstructor
public class InsuranceService {

    private static final Map<InsuranceClaimStatus, Set<InsuranceClaimStatus>> TRANSITIONS = Map.of(
            InsuranceClaimStatus.DRAFT, EnumSet.of(InsuranceClaimStatus.SUBMITTED),
            InsuranceClaimStatus.SUBMITTED, EnumSet.of(InsuranceClaimStatus.UNDER_REVIEW),
            InsuranceClaimStatus.UNDER_REVIEW, EnumSet.of(InsuranceClaimStatus.APPROVED,
                    InsuranceClaimStatus.PARTIALLY_APPROVED, InsuranceClaimStatus.REJECTED),
            InsuranceClaimStatus.APPROVED, EnumSet.of(InsuranceClaimStatus.SETTLED),
            InsuranceClaimStatus.PARTIALLY_APPROVED, EnumSet.of(InsuranceClaimStatus.SETTLED),
            InsuranceClaimStatus.REJECTED, EnumSet.noneOf(InsuranceClaimStatus.class),
            InsuranceClaimStatus.SETTLED, EnumSet.noneOf(InsuranceClaimStatus.class));

    private final InsurancePolicyRepository policyRepository;
    private final InsuranceClaimRepository claimRepository;
    private final InsuranceDocumentRepository documentRepository;
    private final PatientService patientService;
    private final FieldCipher cipher;
    private final FileStorage storage;
    private final UploadValidator uploadValidator;
    private final NotificationService notificationService;
    private final AuditService auditService;
    private final AppProperties properties;
    private final Clock clock;

    public record Download(InputStream stream, String contentType, String fileName, long size) {
    }

    // ------------------------------------------------------------------ policies

    @Transactional(readOnly = true)
    public List<PolicyResponse> listPolicies(Actor actor) {
        Patient patient = patientService.requireSelf(actor);
        List<InsurancePolicy> policies = policyRepository.findForPatient(patient.getId());
        Map<Long, List<InsuranceDocumentResponse>> docs = policyDocuments(policies.stream().map(InsurancePolicy::getId).toList());
        LocalDate today = today();
        return policies.stream().map(p -> toResponse(p, docs.getOrDefault(p.getId(), List.of()),
                claimRepository.countByPolicy_Id(p.getId()), today)).toList();
    }

    @Transactional(readOnly = true)
    public PolicyResponse getPolicy(Actor actor, String rawId) {
        InsurancePolicy p = ownedPolicy(actor, rawId);
        return toResponse(p, policyDocuments(List.of(p.getId())).getOrDefault(p.getId(), List.of()),
                claimRepository.countByPolicy_Id(p.getId()), today());
    }

    /** Full identifiers for the owner only, decrypted on demand and audited. */
    @Transactional
    public Map<String, String> policyIdentifiers(Actor actor, String rawId) {
        InsurancePolicy p = ownedPolicy(actor, rawId);
        auditService.success(actor, "INSURANCE_IDENTIFIERS_VIEWED", "INSURANCE_POLICY", p.getId(), p.getPatient().getId());
        Map<String, String> result = new LinkedHashMap<>();
        result.put("policyNumber", cipher.decrypt(p.getPolicyNumber()));
        result.put("memberId", p.getMemberId() == null ? null : cipher.decrypt(p.getMemberId()));
        return result;
    }

    @Transactional
    public PolicyResponse createPolicy(Actor actor, PolicyRequest request) {
        Patient patient = patientService.requireSelf(actor);
        InsurancePolicy p = InsurancePolicy.builder().patient(patient).build();
        apply(p, request, true);
        if (policyRepository.existsByPatient_IdAndPolicyNumberHash(patient.getId(), p.getPolicyNumberHash())) {
            throw new ConflictException("DUPLICATE_POLICY", "This policy number is already saved");
        }
        p = policyRepository.save(p);
        auditService.success(actor, "INSURANCE_POLICY_CREATED", "INSURANCE_POLICY", p.getId(), patient.getId());
        return toResponse(p, List.of(), 0, today());
    }

    @Transactional
    public PolicyResponse updatePolicy(Actor actor, String rawId, PolicyRequest request) {
        InsurancePolicy p = ownedPolicy(actor, rawId);
        long claims = claimRepository.countByPolicy_Id(p.getId());
        if (claims > 0 && !p.getCurrency().equals(request.currency())) {
            throw new ConflictException("CURRENCY_LOCKED", "The currency of a policy with claims cannot be changed");
        }
        apply(p, request, false);
        if (policyRepository.existsByPatient_IdAndPolicyNumberHashAndIdNot(p.getPatient().getId(), p.getPolicyNumberHash(), p.getId())) {
            throw new ConflictException("DUPLICATE_POLICY", "This policy number is already saved");
        }
        auditService.success(actor, "INSURANCE_POLICY_UPDATED", "INSURANCE_POLICY", p.getId(), p.getPatient().getId());
        return toResponse(policyRepository.save(p), policyDocuments(List.of(p.getId())).getOrDefault(p.getId(), List.of()),
                claims, today());
    }

    @Transactional
    public void deletePolicy(Actor actor, String rawId) {
        InsurancePolicy p = ownedPolicy(actor, rawId);
        if (claimRepository.countByPolicy_Id(p.getId()) > 0) {
            throw new ConflictException("POLICY_HAS_CLAIMS", "Policies with claims cannot be deleted");
        }
        List<InsuranceDocument> docs = documentRepository.findByPolicyIdInOrderByIdAsc(List.of(p.getId()));
        documentRepository.deleteAll(docs);
        deleteFilesAfterCommit(docs.stream().map(InsuranceDocument::getStorageKey).toList());
        policyRepository.delete(p);
        auditService.success(actor, "INSURANCE_POLICY_DELETED", "INSURANCE_POLICY", p.getId(), p.getPatient().getId());
    }

    private void apply(InsurancePolicy p, PolicyRequest r, boolean creating) {
        LocalDate start = SlotTimes.parseDate(r.startDate(), "startDate");
        LocalDate end = SlotTimes.parseDate(r.endDate(), "endDate");
        if (end.isBefore(start)) {
            throw invalid("endDate", "Enter valid policy dates with the end on or after the start");
        }
        String policyNumber = r.policyNumber().trim();
        String memberId = r.memberId().trim();
        p.setProviderName(r.provider().trim());
        p.setPlanName(r.plan().trim());
        p.setPolicyNumber(cipher.encrypt(policyNumber));
        p.setMemberId(cipher.encrypt(memberId));
        p.setIdentifiersEncrypted(true);
        p.setPolicyNumberHash(cipher.blindIndex(policyNumber.toUpperCase(Locale.ROOT)));
        p.setPolicyNumberLast4(Masking.lastFour(policyNumber));
        p.setMemberIdLast4(Masking.lastFour(memberId));
        p.setSumInsured(r.coverage());
        p.setCurrency(r.currency());
        p.setStatus(InsurancePolicyStatus.valueOf(r.status()));
        p.setStartDate(start);
        p.setEndDate(end);
        p.setCoverageNotes(Texts.trimToNull(r.coverageNotes()));
        if (r.coverages() != null || creating) {
            p.getCoverages().clear();
            if (r.coverages() != null) {
                for (PolicyRequest.Coverage c : r.coverages()) {
                    p.getCoverages().add(InsuranceCoverage.builder().policy(p).coverageType(c.name().trim())
                            .limitText(Texts.trimToNull(c.limit())).description(Texts.trimToNull(c.description())).build());
                }
            }
        }
    }

    // ------------------------------------------------------------------ claims

    @Transactional(readOnly = true)
    public List<ClaimResponse> listClaims(Actor actor) {
        Patient patient = patientService.requireSelf(actor);
        List<InsuranceClaim> claims = claimRepository.findForPatient(patient.getId());
        Map<Long, List<InsuranceDocumentResponse>> docs = claimDocuments(claims.stream().map(InsuranceClaim::getId).toList());
        return claims.stream().map(c -> toResponse(c, docs.getOrDefault(c.getId(), List.of()))).toList();
    }

    @Transactional(readOnly = true)
    public ClaimResponse getClaim(Actor actor, String rawId) {
        InsuranceClaim c = ownedClaim(actor, rawId);
        return toResponse(c, claimDocuments(List.of(c.getId())).getOrDefault(c.getId(), List.of()));
    }

    @Transactional
    public ClaimResponse createClaim(Actor actor, ClaimRequest request) {
        Patient patient = patientService.requireSelf(actor);
        InsurancePolicy policy = policyRepository.findByIdAndPatient_Id(Ids.parse(request.policyId(), "Policy"), patient.getId())
                .orElseThrow(() -> invalid("policyId", "Select one of your insurance policies"));
        LocalDate serviceDate = validateClaim(request, policy);
        Instant now = Instant.now(clock);
        InsuranceClaim claim = InsuranceClaim.builder()
                .patient(patient)
                .policy(policy)
                .claimNumber(Hashing.randomReference("CLM-" + serviceDate.getYear() + "-", 8))
                .hospitalName(request.hospital().trim())
                .claimType(request.type())
                .serviceDate(serviceDate)
                .description(request.description().trim())
                .currency(policy.getCurrency())
                .claimAmount(request.amount())
                .approvedAmount(BigDecimal.ZERO)
                .status(InsuranceClaimStatus.DRAFT)
                .build();
        addEvent(claim, InsuranceClaimStatus.DRAFT, "Draft created", actor, now);
        claim = claimRepository.save(claim);
        auditService.success(actor, "INSURANCE_CLAIM_CREATED", "INSURANCE_CLAIM", claim.getId(), patient.getId());
        return toResponse(claim, List.of());
    }

    @Transactional
    public ClaimResponse updateClaim(Actor actor, String rawId, ClaimRequest request) {
        InsuranceClaim claim = ownedClaim(actor, rawId);
        requireDraft(claim);
        InsurancePolicy policy = policyRepository.findByIdAndPatient_Id(Ids.parse(request.policyId(), "Policy"),
                        claim.getPatient().getId())
                .orElseThrow(() -> invalid("policyId", "Select one of your insurance policies"));
        LocalDate serviceDate = validateClaim(request, policy);
        claim.setPolicy(policy);
        claim.setHospitalName(request.hospital().trim());
        claim.setClaimType(request.type());
        claim.setServiceDate(serviceDate);
        claim.setDescription(request.description().trim());
        claim.setCurrency(policy.getCurrency());
        claim.setClaimAmount(request.amount());
        auditService.success(actor, "INSURANCE_CLAIM_UPDATED", "INSURANCE_CLAIM", claim.getId(), claim.getPatient().getId());
        return toResponse(claimRepository.save(claim), claimDocuments(List.of(claim.getId())).getOrDefault(claim.getId(), List.of()));
    }

    @Transactional
    public void deleteClaim(Actor actor, String rawId) {
        InsuranceClaim claim = ownedClaim(actor, rawId);
        requireDraft(claim);
        List<InsuranceDocument> docs = documentRepository.findByClaimIdInOrderByIdAsc(List.of(claim.getId()));
        documentRepository.deleteAll(docs);
        deleteFilesAfterCommit(docs.stream().map(InsuranceDocument::getStorageKey).toList());
        claimRepository.delete(claim);
        auditService.success(actor, "INSURANCE_CLAIM_DELETED", "INSURANCE_CLAIM", claim.getId(), claim.getPatient().getId());
    }

    /** DRAFT → SUBMITTED. Submission is recorded internally; nothing is transmitted to an insurer. */
    @Transactional
    public ClaimResponse submitClaim(Actor actor, String rawId) {
        InsuranceClaim claim = ownedClaim(actor, rawId);
        requireDraft(claim);
        validateClaim(new ClaimRequest(Ids.str(claim.getPolicy().getId()), claim.getHospitalName(), claim.getClaimAmount(),
                claim.getServiceDate().toString(), claim.getClaimType(), claim.getDescription()), claim.getPolicy());
        Instant now = Instant.now(clock);
        claim.setStatus(InsuranceClaimStatus.SUBMITTED);
        claim.setSubmittedAt(LocalDateTime.ofInstant(now, ZoneOffset.UTC));
        addEvent(claim, InsuranceClaimStatus.SUBMITTED, "Submitted for internal review; not transmitted to an insurer", actor, now);
        auditService.success(actor, "INSURANCE_CLAIM_SUBMITTED", "INSURANCE_CLAIM", claim.getId(), claim.getPatient().getId());
        return toResponse(claimRepository.save(claim), claimDocuments(List.of(claim.getId())).getOrDefault(claim.getId(), List.of()));
    }

    /**
     * Internal review workflow (ADMIN). Labeled as such in every response and history note.
     * Patients cannot approve or settle their own claims.
     */
    @Transactional
    public ClaimResponse decide(Actor actor, String rawId, ClaimDecisionRequest request) {
        actor.require(Role.ADMIN);
        InsuranceClaim claim = claimRepository.findDetailed(Ids.parse(rawId, "Claim"))
                .orElseThrow(() -> new ResourceNotFoundException("Claim not found"));
        InsuranceClaimStatus next = InsuranceClaimStatus.valueOf(request.status());
        if (!TRANSITIONS.get(claim.getStatus()).contains(next)) {
            throw new ConflictException("INVALID_TRANSITION", "This claim status transition is not allowed");
        }
        Instant now = Instant.now(clock);
        LocalDateTime nowUtc = LocalDateTime.ofInstant(now, ZoneOffset.UTC);
        String note;
        switch (next) {
            case APPROVED -> {
                claim.setApprovedAmount(claim.getClaimAmount());
                claim.setApprovedAt(nowUtc);
                note = "Approved in internal workflow (no insurer decision)";
            }
            case PARTIALLY_APPROVED -> {
                BigDecimal amount = request.approvedAmount();
                if (amount == null || amount.signum() <= 0 || amount.compareTo(claim.getClaimAmount()) >= 0) {
                    throw invalid("approvedAmount", "Partial approval must be positive and below the claimed amount");
                }
                claim.setApprovedAmount(amount);
                claim.setApprovedAt(nowUtc);
                note = "Partially approved in internal workflow (no insurer decision)";
            }
            case REJECTED -> {
                String reason = Texts.trimToNull(request.reason());
                if (reason == null || reason.length() < 5) {
                    throw invalid("reason", "Enter a rejection reason of 5 to 500 characters");
                }
                claim.setApprovedAmount(BigDecimal.ZERO);
                claim.setRejectionReason(reason);
                claim.setRejectedAt(nowUtc);
                note = "Rejected in internal workflow (no insurer decision)";
            }
            case SETTLED -> {
                claim.setSettledAt(nowUtc);
                note = "Marked settled in internal workflow; no payment was made by this system";
            }
            default -> note = "Moved to internal review";
        }
        claim.setStatus(next);
        addEvent(claim, next, note, actor, now);
        claimRepository.save(claim);
        notificationService.notify(claim.getPatient().getUser().getId(), "InsuranceClaimUpdated", "Claim status updated",
                "Your claim " + claim.getClaimNumber() + " is now " + next.name().replace('_', ' ').toLowerCase(Locale.ROOT)
                        + " (internal workflow).", "/app/insurance/claims/" + claim.getId(), "INSURANCE_CLAIM", claim.getId());
        auditService.success(actor, "INSURANCE_CLAIM_" + next.name(), "INSURANCE_CLAIM", claim.getId(), claim.getPatient().getId());
        return toResponse(claim, claimDocuments(List.of(claim.getId())).getOrDefault(claim.getId(), List.of()));
    }

    LocalDate validateClaim(ClaimRequest r, InsurancePolicy policy) {
        LocalDate today = today();
        LocalDate date = SlotTimes.parseDate(r.date(), "date");
        if (date.isAfter(today)) {
            throw invalid("date", "Choose a valid service date that is not in the future");
        }
        if (policy.getStartDate() == null || policy.getEndDate() == null
                || date.isBefore(policy.getStartDate()) || date.isAfter(policy.getEndDate())) {
            throw invalid("date", "The service date must fall within this policy period");
        }
        InsurancePolicyStatus status = policy.effectiveStatus(today);
        if (status == InsurancePolicyStatus.CANCELLED || status == InsurancePolicyStatus.PENDING) {
            throw new UnprocessableException("POLICY_NOT_ELIGIBLE", "Use an active or historically covered policy for this claim");
        }
        if (policy.getSumInsured() == null || r.amount().compareTo(policy.getSumInsured()) > 0) {
            throw invalid("amount", "Enter a positive claim amount within the policy sum insured");
        }
        if (r.amount().scale() > 2) {
            throw invalid("amount", "Use at most two decimal places");
        }
        return date;
    }

    // ------------------------------------------------------------------ documents

    @Transactional
    public InsuranceDocumentResponse addPolicyDocument(Actor actor, String rawPolicyId, MultipartFile file) {
        InsurancePolicy p = ownedPolicy(actor, rawPolicyId);
        if (documentRepository.countByPolicyId(p.getId()) >= properties.getUpload().getMaxInsuranceDocuments()) {
            throw new UnprocessableException("DOCUMENT_LIMIT", "A policy can hold at most "
                    + properties.getUpload().getMaxInsuranceDocuments() + " documents");
        }
        InsuranceDocument d = store(p.getPatient().getId(), file);
        d.setPolicyId(p.getId());
        d = documentRepository.save(d);
        auditService.success(actor, "INSURANCE_DOCUMENT_UPLOADED", "INSURANCE_POLICY", p.getId(), p.getPatient().getId());
        return toResponse(d);
    }

    @Transactional
    public InsuranceDocumentResponse addClaimDocument(Actor actor, String rawClaimId, MultipartFile file) {
        InsuranceClaim c = ownedClaim(actor, rawClaimId);
        requireDraft(c);
        if (documentRepository.countByClaimId(c.getId()) >= properties.getUpload().getMaxInsuranceDocuments()) {
            throw new UnprocessableException("DOCUMENT_LIMIT", "A claim can hold at most "
                    + properties.getUpload().getMaxInsuranceDocuments() + " documents");
        }
        InsuranceDocument d = store(c.getPatient().getId(), file);
        d.setClaimId(c.getId());
        d = documentRepository.save(d);
        auditService.success(actor, "INSURANCE_DOCUMENT_UPLOADED", "INSURANCE_CLAIM", c.getId(), c.getPatient().getId());
        return toResponse(d);
    }

    @Transactional
    public Download downloadDocument(Actor actor, String rawDocumentId) {
        InsuranceDocument d = ownedDocument(actor, rawDocumentId);
        auditService.success(actor, "INSURANCE_DOCUMENT_DOWNLOADED", "INSURANCE_DOCUMENT", d.getId(), d.getPatientId());
        return new Download(storage.open(d.getStorageKey()), d.getContentType(), d.getOriginalFileName(), d.getSizeBytes());
    }

    @Transactional
    public void deleteDocument(Actor actor, String rawDocumentId) {
        InsuranceDocument d = ownedDocument(actor, rawDocumentId);
        if (d.getClaimId() != null) {
            InsuranceClaim claim = claimRepository.findById(d.getClaimId()).orElseThrow();
            requireDraft(claim);
        }
        documentRepository.delete(d);
        deleteFilesAfterCommit(List.of(d.getStorageKey()));
        auditService.success(actor, "INSURANCE_DOCUMENT_DELETED", "INSURANCE_DOCUMENT", d.getId(), d.getPatientId());
    }

    private InsuranceDocument store(Long patientId, MultipartFile file) {
        UploadValidator.ValidatedFile v = uploadValidator.validate(file);
        String key = storage.put(v.bytes(), v.contentType());
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status != STATUS_COMMITTED) {
                        storage.delete(key);
                    }
                }
            });
        }
        InsuranceDocument d = new InsuranceDocument();
        d.setPatientId(patientId);
        d.setStorageKey(key);
        d.setOriginalFileName(v.safeName());
        d.setContentType(v.contentType());
        d.setSizeBytes(v.bytes().length);
        d.setSha256(Hashing.sha256Hex(v.bytes()));
        d.setCreatedAt(Instant.now(clock));
        return d;
    }

    private void deleteFilesAfterCommit(List<String> keys) {
        if (keys.isEmpty() || !TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                keys.forEach(storage::delete);
            }
        });
    }

    // ------------------------------------------------------------------ provider (NFC) view

    /** Active policies only, identifiers masked, no documents or claim details. */
    @Transactional(readOnly = true)
    public List<PatientSummaryResponse.InsuranceSummary> maskedActiveSummaries(Long patientId) {
        LocalDate today = today();
        return policyRepository.findForPatient(patientId).stream()
                .filter(p -> p.effectiveStatus(today) == InsurancePolicyStatus.ACTIVE)
                .map(p -> new PatientSummaryResponse.InsuranceSummary(p.displayProvider(), p.getPlanName(),
                        Masking.mask(p.getPolicyNumberLast4()), Masking.mask(p.getMemberIdLast4()), "ACTIVE",
                        String.valueOf(p.getStartDate()), String.valueOf(p.getEndDate()), p.getCurrency()))
                .toList();
    }

    // ------------------------------------------------------------------ helpers

    private InsurancePolicy ownedPolicy(Actor actor, String rawId) {
        Patient patient = patientService.requireSelf(actor);
        return policyRepository.findByIdAndPatient_Id(Ids.parse(rawId, "Policy"), patient.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Policy not found"));
    }

    private InsuranceClaim ownedClaim(Actor actor, String rawId) {
        Patient patient = patientService.requireSelf(actor);
        return claimRepository.findByIdAndPatient_Id(Ids.parse(rawId, "Claim"), patient.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Claim not found"));
    }

    private InsuranceDocument ownedDocument(Actor actor, String rawId) {
        Patient patient = patientService.requireSelf(actor);
        return documentRepository.findById(Ids.parse(rawId, "Document"))
                .filter(d -> d.getPatientId().equals(patient.getId()))
                .orElseThrow(() -> new ResourceNotFoundException("Document not found"));
    }

    private static void requireDraft(InsuranceClaim claim) {
        if (claim.getStatus() != InsuranceClaimStatus.DRAFT) {
            throw new ConflictException("CLAIM_LOCKED", "Submitted claims and their documents are read-only");
        }
    }

    private static void addEvent(InsuranceClaim claim, InsuranceClaimStatus status, String note, Actor actor, Instant at) {
        InsuranceClaimEvent e = new InsuranceClaimEvent();
        e.setClaim(claim);
        e.setStatus(status);
        e.setNote(note);
        e.setActorUserId(actor.userId());
        e.setOccurredAt(at);
        claim.getEvents().add(e);
    }

    private Map<Long, List<InsuranceDocumentResponse>> policyDocuments(Collection<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return documentRepository.findByPolicyIdInOrderByIdAsc(ids).stream()
                .collect(Collectors.groupingBy(InsuranceDocument::getPolicyId, Collectors.mapping(InsuranceService::toResponse, Collectors.toList())));
    }

    private Map<Long, List<InsuranceDocumentResponse>> claimDocuments(Collection<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return documentRepository.findByClaimIdInOrderByIdAsc(ids).stream()
                .collect(Collectors.groupingBy(InsuranceDocument::getClaimId, Collectors.mapping(InsuranceService::toResponse, Collectors.toList())));
    }

    private LocalDate today() {
        return ZonedDateTime.now(clock).withZoneSameInstant(properties.zone()).toLocalDate();
    }

    private static BadRequestException invalid(String field, String message) {
        return new BadRequestException("VALIDATION_FAILED", "Invalid request payload", Map.of(field, message));
    }

    static InsuranceDocumentResponse toResponse(InsuranceDocument d) {
        return new InsuranceDocumentResponse(Ids.str(d.getId()), d.getOriginalFileName(), d.getContentType(), d.getSizeBytes(),
                d.getCreatedAt());
    }

    static PolicyResponse toResponse(InsurancePolicy p, List<InsuranceDocumentResponse> docs, long claims, LocalDate today) {
        return new PolicyResponse(
                Ids.str(p.getId()),
                Ids.str(p.getPatient().getId()),
                p.displayProvider(),
                p.getPlanName(),
                Masking.mask(p.getPolicyNumberLast4()),
                Masking.mask(p.getMemberIdLast4()),
                p.getSumInsured(),
                p.getCurrency(),
                p.effectiveStatus(today).name(),
                p.getStatus().name(),
                String.valueOf(p.getStartDate()),
                String.valueOf(p.getEndDate()),
                p.getCoverageNotes(),
                p.getCoverages().stream().map(c -> new PolicyResponse.Coverage(c.getCoverageType(),
                        c.getLimitText() != null ? c.getLimitText() : c.getCoverageLimit() == null ? null
                                : c.getCoverageLimit().toPlainString(), c.getDescription())).toList(),
                docs,
                claims,
                "SELF_REPORTED",
                p.getCreatedAt() == null ? null : p.getCreatedAt().toInstant(ZoneOffset.UTC).toString());
    }

    static ClaimResponse toResponse(InsuranceClaim c, List<InsuranceDocumentResponse> docs) {
        return new ClaimResponse(
                Ids.str(c.getId()),
                c.getClaimNumber(),
                Ids.str(c.getPatient().getId()),
                Ids.str(c.getPolicy().getId()),
                c.getHospitalName() != null ? c.getHospitalName() : c.getHospital() == null ? null : c.getHospital().getName(),
                c.getClaimAmount(),
                c.getApprovedAmount() == null ? BigDecimal.ZERO : c.getApprovedAmount(),
                c.getCurrency() != null ? c.getCurrency() : c.getPolicy().getCurrency(),
                c.getServiceDate() == null ? null : c.getServiceDate().toString(),
                c.getStatus().name(),
                c.getClaimType(),
                c.getDescription(),
                c.getRejectionReason() == null ? "" : c.getRejectionReason(),
                docs,
                c.getEvents().stream().map(e -> new ClaimResponse.Event(e.getStatus().name(), e.getOccurredAt(), e.getNote())).toList(),
                false,
                "INTERNAL_WORKFLOW",
                c.getCreatedAt() == null ? null : c.getCreatedAt().toInstant(ZoneOffset.UTC).toString());
    }
}
