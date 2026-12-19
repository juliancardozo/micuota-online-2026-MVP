package com.micuota.mvp.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.micuota.mvp.domain.OperationStatus;
import com.micuota.mvp.domain.PaidMethod;
import com.micuota.mvp.domain.Course;
import com.micuota.mvp.domain.PaymentFlowType;
import com.micuota.mvp.domain.PaymentOperation;
import com.micuota.mvp.domain.PaymentProviderType;
import com.micuota.mvp.domain.ReconciliationIssue;
import com.micuota.mvp.domain.TeacherProfile;
import com.micuota.mvp.domain.Tenant;
import com.micuota.mvp.domain.User;
import com.micuota.mvp.domain.UserRole;
import com.micuota.mvp.repository.CourseRepository;
import com.micuota.mvp.repository.PaymentOperationRepository;
import com.micuota.mvp.repository.TeacherProfileRepository;
import com.micuota.mvp.repository.UserRepository;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);
    private static final ObjectMapper RAW_JSON = new ObjectMapper();
    private static final List<String> SUPPORTED_CURRENCIES = List.of("ARS", "UYU", "USD");

    private final TeacherProfileRepository teacherProfileRepository;
    private final PaymentOperationRepository paymentOperationRepository;
    private final UserRepository userRepository;
    private final CourseRepository courseRepository;
    private final PaymentNotificationService paymentNotificationService;
    private final SaasMetricsService saasMetricsService;
    private final PaymentEventService paymentEventService;
    private final Map<PaymentProviderType, PaymentProviderGateway> gateways;

    @Value("${app.base-url}")
    private String appBaseUrl;

    @Value("${app.frontend-base-url:${app.base-url}}")
    private String frontendBaseUrl;

    @Value("${app.payments.default-provider:PROMETEO}")
    private String defaultProviderName;

    @Value("${app.payments.fallback-provider:MERCADOPAGO}")
    private String fallbackProviderName;

    public PaymentService(
        TeacherProfileRepository teacherProfileRepository,
        PaymentOperationRepository paymentOperationRepository,
        UserRepository userRepository,
        CourseRepository courseRepository,
        PaymentNotificationService paymentNotificationService,
        SaasMetricsService saasMetricsService,
        PaymentEventService paymentEventService,
        List<PaymentProviderGateway> providers
    ) {
        this.teacherProfileRepository = teacherProfileRepository;
        this.paymentOperationRepository = paymentOperationRepository;
        this.userRepository = userRepository;
        this.courseRepository = courseRepository;
        this.paymentNotificationService = paymentNotificationService;
        this.saasMetricsService = saasMetricsService;
        this.paymentEventService = paymentEventService;
        this.gateways = new EnumMap<>(PaymentProviderType.class);
        providers.forEach(p -> this.gateways.put(p.provider(), p));
    }

    @Transactional
    public PaymentOperation createOneTime(CreatePaymentRequest request) {
        return createOperation(PaymentFlowType.ONE_TIME, request, null);
    }

    @Transactional
    public PaymentOperation createSubscription(CreatePaymentRequest request) {
        return createOperation(PaymentFlowType.SUBSCRIPTION, request, null);
    }

    @Transactional(readOnly = true)
    public List<PaymentOperation> lastOperationsByTeacher(Long teacherId) {
        return paymentOperationRepository.findTop20ByTeacherIdOrderByCreatedAtDesc(teacherId);
    }

    /** Traduce el identificador opaco del link de pago al cobro. */
    @Transactional(readOnly = true)
    public Long operationIdByPublicToken(String publicToken) {
        return requireByPublicToken(publicToken).getId();
    }

    private PaymentOperation requireByPublicToken(String publicToken) {
        return paymentOperationRepository.findByPublicToken(publicToken)
            .orElseThrow(() -> new IllegalArgumentException("Operacion no encontrada"));
    }

    @Transactional(readOnly = true)
    public PaymentPublicView getPublicView(String publicToken) {
        PaymentOperation operation = requireByPublicToken(publicToken);

        TeacherProfile teacherProfile = teacherProfileRepository.findById(operation.getTeacherId())
            .orElseThrow(() -> new IllegalArgumentException("Perfil profesional no encontrado"));

        return new PaymentPublicView(
            operation.getId(),
            teacherProfile.getDisplayName(),
            operation.getDescription(),
            operation.getAmount(),
            operation.getCurrency(),
            operation.getFlowType(),
            operation.getProvider(),
            operation.getStatus(),
            // Para un cobro manual no hay boton de pago externo: el link es esta misma pagina.
            operation.getProvider() == PaymentProviderType.MANUAL ? null : operation.getCheckoutUrl(),
            teacherProfile.getTransferAlias(),
            teacherProfile.getTransferBankName(),
            teacherProfile.getTransferAccountNumber(),
            teacherProfile.getTransferAccountHolder(),
            teacherProfile.getOtherPaymentInstructions(),
            operation.getPaidMethod(),
            operation.getPaidAt()
        );
    }

    @Transactional(readOnly = true)
    public List<PaymentOperation> lastOperationsByUser(Long userId) {
        Long teacherProfileId = resolveTeacherProfileIdByUserId(userId);
        return paymentOperationRepository.findTop20ByTeacherIdOrderByCreatedAtDesc(teacherProfileId);
    }

    @Transactional(readOnly = true)
    public List<PaymentOperation> lastOperationsForBackoffice(
        Long tenantId,
        Long userId,
        UserRole role,
        Long teacherUserId
    ) {
        List<Long> teacherProfileIds = resolveTeacherProfileIdsForBackoffice(tenantId, userId, role, teacherUserId);
        if (teacherProfileIds.isEmpty()) {
            return List.of();
        }
        if (teacherProfileIds.size() == 1) {
            return paymentOperationRepository.findTop20ByTeacherIdOrderByCreatedAtDesc(teacherProfileIds.get(0));
        }
        // Vista de academia: todos los profes juntos, por eso el tope es mas alto que el de un solo profe.
        return paymentOperationRepository.findByTeacherIdInOrderByCreatedAtDesc(teacherProfileIds).stream()
            .limit(300)
            .toList();
    }

    @Transactional(readOnly = true)
    public List<PaymentOperation> lastOperationsByUserAndCourse(Long userId, Long courseId) {
        Long teacherProfileId = resolveTeacherProfileIdByUserId(userId);
        return paymentOperationRepository.findTop50ByTeacherIdAndCourseIdOrderByCreatedAtDesc(teacherProfileId, courseId);
    }

    @Transactional(readOnly = true)
    public List<PaymentOperation> lastOperationsForBackofficeAndCourse(
        Long tenantId,
        Long userId,
        UserRole role,
        Long teacherUserId,
        Long courseId
    ) {
        List<Long> teacherProfileIds = resolveTeacherProfileIdsForBackoffice(tenantId, userId, role, teacherUserId);
        if (teacherProfileIds.isEmpty()) {
            return List.of();
        }
        if (teacherProfileIds.size() == 1) {
            return paymentOperationRepository.findTop50ByTeacherIdAndCourseIdOrderByCreatedAtDesc(teacherProfileIds.get(0), courseId);
        }
        return paymentOperationRepository.findTop50ByTeacherIdInAndCourseIdOrderByCreatedAtDesc(teacherProfileIds, courseId);
    }

    @Transactional(readOnly = true)
    public List<PaymentEventView> timelineByUserAndOperation(Long userId, Long operationId) {
        Long teacherProfileId = resolveTeacherProfileIdByUserId(userId);
        PaymentOperation operation = paymentOperationRepository.findById(operationId)
            .orElseThrow(() -> new IllegalArgumentException("Operacion no encontrada: " + operationId));
        if (!operation.getTeacherId().equals(teacherProfileId)) {
            throw new IllegalArgumentException("Operacion fuera del perfil profesional");
        }
        return paymentEventService.lastEventsForOperation(operationId);
    }

    @Transactional(readOnly = true)
    public List<PaymentEventView> timelineForBackoffice(
        Long tenantId,
        Long userId,
        UserRole role,
        Long teacherUserId,
        Long operationId
    ) {
        List<Long> teacherProfileIds = resolveTeacherProfileIdsForBackoffice(tenantId, userId, role, teacherUserId);
        PaymentOperation operation = paymentOperationRepository.findById(operationId)
            .orElseThrow(() -> new IllegalArgumentException("Operacion no encontrada: " + operationId));
        if (!teacherProfileIds.contains(operation.getTeacherId())) {
            throw new IllegalArgumentException("Operacion fuera del contexto profesional");
        }
        return paymentEventService.lastEventsForOperation(operationId);
    }

    @Transactional(readOnly = true)
    public PaymentHealthView paymentHealthByUser(Long userId) {
        Long teacherProfileId = resolveTeacherProfileIdByUserId(userId);
        List<PaymentOperation> operations = paymentOperationRepository.findByTeacherIdOrderByCreatedAtDesc(teacherProfileId);
        return buildPaymentHealth(operations);
    }

    @Transactional(readOnly = true)
    public PaymentHealthView paymentHealthForBackoffice(
        Long tenantId,
        Long userId,
        UserRole role,
        Long teacherUserId
    ) {
        List<Long> teacherProfileIds = resolveTeacherProfileIdsForBackoffice(tenantId, userId, role, teacherUserId);
        List<PaymentOperation> operations = teacherProfileIds.isEmpty()
            ? List.of()
            : paymentOperationRepository.findByTeacherIdInOrderByCreatedAtDesc(teacherProfileIds);
        return buildPaymentHealth(operations);
    }

    private PaymentHealthView buildPaymentHealth(List<PaymentOperation> operations) {
        OffsetDateTime now = OffsetDateTime.now();

        long total = operations.size();
        long success = operations.stream().filter(payment -> payment.getStatus() == OperationStatus.SUCCESS).count();
        long pending = operations.stream().filter(payment -> payment.getStatus() == OperationStatus.CREATED || payment.getStatus() == OperationStatus.PENDING).count();
        long failed = operations.stream().filter(payment -> payment.getStatus() == OperationStatus.FAILURE).count();
        long recovering = operations.stream().filter(payment -> payment.getNextRetryAt() != null && payment.getStatus() != OperationStatus.SUCCESS).count();
        long overdue = operations.stream()
            .filter(payment -> payment.getDueAt() != null && payment.getDueAt().isBefore(now) && payment.getStatus() != OperationStatus.SUCCESS)
            .count();
        long mismatches = operations.stream().filter(payment -> "MISMATCH".equalsIgnoreCase(payment.getReconciliationStatus())).count();

        double successRate = total == 0 ? 0.0 : ((double) success / (double) total) * 100.0;
        String recommendation = buildHealthRecommendation(overdue, failed, mismatches, pending);

        return new PaymentHealthView(
            total,
            success,
            pending,
            failed,
            overdue,
            recovering,
            mismatches,
            Math.round(successRate * 10.0) / 10.0,
            recommendation
        );
    }

    @Transactional
    public PaymentOperation createOneTimeForUser(Long userId, CreateBackofficePaymentRequest request) {
        Long teacherProfileId = resolveTeacherProfileIdByUserId(userId);
        return createOneTime(new CreatePaymentRequest(
            teacherProfileId,
            request.provider(),
            request.description(),
            request.amount(),
            request.currency(),
            request.payerEmail(),
            request.studentUserId(),
            request.courseId()
        ));
    }

    @Transactional
    public PaymentOperation createOneTimeForBackoffice(Long tenantId, Long userId, UserRole role, CreateBackofficePaymentRequest request) {
        return createOneTimeForBackoffice(tenantId, userId, role, request, null);
    }

    @Transactional
    public PaymentOperation createOneTimeForBackoffice(
        Long tenantId,
        Long userId,
        UserRole role,
        CreateBackofficePaymentRequest request,
        String idempotencyKey
    ) {
        Long teacherProfileId = resolveTeacherProfileIdForBackofficeWrite(tenantId, userId, role, request.teacherUserId());
        return createOperation(PaymentFlowType.ONE_TIME, new CreatePaymentRequest(
            teacherProfileId,
            request.provider(),
            request.description(),
            request.amount(),
            request.currency(),
            request.payerEmail(),
            request.studentUserId(),
            request.courseId()
        ), idempotencyKey);
    }

    @Transactional
    public PaymentOperation createSubscriptionForUser(Long userId, CreateBackofficePaymentRequest request) {
        Long teacherProfileId = resolveTeacherProfileIdByUserId(userId);
        return createSubscription(new CreatePaymentRequest(
            teacherProfileId,
            request.provider(),
            request.description(),
            request.amount(),
            request.currency(),
            request.payerEmail(),
            request.studentUserId(),
            request.courseId()
        ));
    }

    @Transactional
    public PaymentOperation createSubscriptionForBackoffice(Long tenantId, Long userId, UserRole role, CreateBackofficePaymentRequest request) {
        return createSubscriptionForBackoffice(tenantId, userId, role, request, null);
    }

    @Transactional
    public PaymentOperation createSubscriptionForBackoffice(
        Long tenantId,
        Long userId,
        UserRole role,
        CreateBackofficePaymentRequest request,
        String idempotencyKey
    ) {
        Long teacherProfileId = resolveTeacherProfileIdForBackofficeWrite(tenantId, userId, role, request.teacherUserId());
        return createOperation(PaymentFlowType.SUBSCRIPTION, new CreatePaymentRequest(
            teacherProfileId,
            request.provider(),
            request.description(),
            request.amount(),
            request.currency(),
            request.payerEmail(),
            request.studentUserId(),
            request.courseId()
        ), idempotencyKey);
    }

    @Transactional
    public PaymentOperation updateStatus(Long operationId, OperationStatus status) {
        PaymentOperation operation = paymentOperationRepository.findById(operationId)
            .orElseThrow(() -> new IllegalArgumentException("Operacion no encontrada: " + operationId));
        OperationStatus previousStatus = operation.getStatus();
        applyStatusUpdate(operation, status, null);
        PaymentOperation saved = paymentOperationRepository.save(operation);
        recordStatusEvent(saved, previousStatus, status, null);
        saasMetricsService.recordPaymentStatusChanged(status);
        return saved;
    }

    /**
     * Aplica un pago leido de la API de Mercado Pago sobre el cobro, bloqueado (SELECT ... FOR UPDATE) para que los
     * webhooks simultaneos se procesen en serie. Solo acredita si importe, moneda y cuenta coinciden con el cobro; lo
     * demas queda en el historial y marcado para revisar. Siempre registra WEBHOOK_RECEIVED.
     */
    @Transactional
    public PaymentOperation applyMercadoPagoPayment(
        Long operationId,
        OperationStatus status,
        String rawEvent,
        MercadoPagoPaymentDetails payment
    ) {
        PaymentOperation operation = lockOperation(operationId);
        OperationStatus previousStatus = operation.getStatus();
        boolean samePayment = payment.paymentId().equals(operation.getMpPaymentId());

        if (samePayment && isOlder(payment.lastUpdatedAt(), operation.getMpLastUpdatedAt())) {
            log.info("Webhook atrasado ignorado operationId={} mpPaymentId={}", operationId, payment.paymentId());
            recordWebhookEvent(operation, rawEvent);
            return operation;
        }

        if (previousStatus == OperationStatus.SUCCESS && !samePayment) {
            // Una suscripcion recibe un pago nuevo cada mes sobre el mismo cobro; en el resto es un segundo pago.
            boolean nextInstallment = operation.getFlowType() == PaymentFlowType.SUBSCRIPTION && operation.getMpPaymentId() != null;
            if (status != OperationStatus.SUCCESS) {
                log.info("Intento de pago posterior ignorado operationId={} mpPaymentId={}", operationId, payment.paymentId());
                recordWebhookEvent(operation, rawEvent);
                return operation;
            }
            if (!nextInstallment) {
                return flagForReview(operation, ReconciliationIssue.DUPLICATE_PAYMENT, payment, rawEvent);
            }
        }

        if (status == OperationStatus.SUCCESS) {
            ReconciliationIssue issue = verifyPayment(operation, payment);
            if (issue != null) {
                return flagForReview(operation, issue, payment, rawEvent);
            }
        }

        storePaymentDetails(operation, payment);
        ReconciliationIssue reversal = reversalOf(payment);
        if (reversal != null) {
            operation.setReconciliationDetail(reversal.detailFor(payment.paymentId()));
        } else if (status == OperationStatus.SUCCESS && !ReconciliationIssue.isUnassignedMoney(operation.getReconciliationDetail())) {
            operation.setReconciliationDetail(null);
        }

        if (previousStatus != status) {
            appendRawResponseEvent(operation, rawEvent);
            applyStatusUpdate(operation, status, reversal == null ? null : reversal.name());
        } else if (operation.getReconciliationDetail() != null) {
            operation.setReconciliationStatus("MISMATCH");
        }
        PaymentOperation saved = paymentOperationRepository.save(operation);
        recordWebhookEvent(saved, rawEvent);
        recordStatusEvent(saved, previousStatus, status, rawEvent);
        if (previousStatus != status) {
            saasMetricsService.recordPaymentStatusChanged(status);
        }
        return saved;
    }

    /** La autorizacion de una suscripcion no es un pago: no acredita ni revierte lo ya cobrado. */
    @Transactional
    public PaymentOperation applyMercadoPagoPreapproval(Long operationId, OperationStatus status, String rawEvent) {
        PaymentOperation operation = lockOperation(operationId);
        OperationStatus previousStatus = operation.getStatus();
        OperationStatus next = status == OperationStatus.SUCCESS ? OperationStatus.PENDING : status;
        if (previousStatus != OperationStatus.SUCCESS && previousStatus != next) {
            appendRawResponseEvent(operation, rawEvent);
            applyStatusUpdate(operation, next, next == OperationStatus.FAILURE ? "SUBSCRIPTION_STOPPED" : null);
            operation = paymentOperationRepository.save(operation);
            recordStatusEvent(operation, previousStatus, next, rawEvent);
            saasMetricsService.recordPaymentStatusChanged(next);
        }
        recordWebhookEvent(operation, rawEvent);
        return operation;
    }

    private PaymentOperation lockOperation(Long operationId) {
        return paymentOperationRepository.findByIdForUpdate(operationId)
            .orElseThrow(() -> new IllegalArgumentException("Operacion no encontrada"));
    }

    private ReconciliationIssue verifyPayment(PaymentOperation operation, MercadoPagoPaymentDetails payment) {
        if (payment.currency() == null || !payment.currency().equalsIgnoreCase(operation.getCurrency())) {
            return ReconciliationIssue.CURRENCY_MISMATCH;
        }
        if (payment.transactionAmount() == null || payment.transactionAmount().compareTo(operation.getAmount()) != 0) {
            return ReconciliationIssue.AMOUNT_MISMATCH;
        }
        // Sin user_id (token pegado a mano) no hay con que comparar: el pago igual se leyo con la credencial del profesional.
        String expectedCollector = teacherProfileRepository.findById(operation.getTeacherId()).map(TeacherProfile::getMpUserId).orElse(null);
        if (expectedCollector != null && !expectedCollector.equals(payment.collectorId())) {
            return ReconciliationIssue.COLLECTOR_MISMATCH;
        }
        return null;
    }

    private static ReconciliationIssue reversalOf(MercadoPagoPaymentDetails payment) {
        if ("charged_back".equalsIgnoreCase(payment.providerStatus())) {
            return ReconciliationIssue.CHARGED_BACK;
        }
        if ("refunded".equalsIgnoreCase(payment.providerStatus())) {
            return ReconciliationIssue.REFUNDED;
        }
        return payment.refundedAmount() != null && payment.refundedAmount().signum() > 0 ? ReconciliationIssue.PARTIAL_REFUND : null;
    }

    private PaymentOperation flagForReview(
        PaymentOperation operation,
        ReconciliationIssue issue,
        MercadoPagoPaymentDetails payment,
        String rawEvent
    ) {
        log.warn("Pago no acreditado, requiere revision operationId={} mpPaymentId={} motivo={}", operation.getId(), payment.paymentId(), issue);
        operation.setReconciliationDetail(issue.detailFor(payment.paymentId()));
        operation.setReconciliationStatus("MISMATCH");
        PaymentOperation saved = paymentOperationRepository.save(operation);
        recordWebhookEvent(saved, rawEvent);
        return saved;
    }

    private static boolean isOlder(OffsetDateTime incoming, OffsetDateTime known) {
        return incoming != null && known != null && incoming.isBefore(known);
    }

    private void storePaymentDetails(PaymentOperation operation, MercadoPagoPaymentDetails payment) {
        boolean samePayment = payment.paymentId().equals(operation.getMpPaymentId());
        operation.setMpPaymentId(payment.paymentId());
        // En una notificacion repetida del mismo pago no se pierden montos que ya habian llegado.
        operation.setMpFeeAmount(keep(samePayment, payment.feeAmount(), operation.getMpFeeAmount()));
        operation.setMpApplicationFeeAmount(keep(samePayment, payment.applicationFeeAmount(), operation.getMpApplicationFeeAmount()));
        operation.setMpNetReceivedAmount(keep(samePayment, payment.netReceivedAmount(), operation.getMpNetReceivedAmount()));
        operation.setMpRefundedAmount(keep(samePayment, payment.refundedAmount(), operation.getMpRefundedAmount()));
        operation.setMpLastUpdatedAt(payment.lastUpdatedAt() == null && samePayment ? operation.getMpLastUpdatedAt() : payment.lastUpdatedAt());
    }

    private static BigDecimal keep(boolean samePayment, BigDecimal incoming, BigDecimal known) {
        return incoming == null && samePayment ? known : incoming;
    }

    @Transactional(readOnly = true)
    public Optional<String> findPublicTokenByCallbackReference(String providerReference, String externalReference) {
        Optional<PaymentOperation> operation = Optional.empty();
        if (externalReference != null && !externalReference.isBlank()) {
            operation = paymentOperationRepository.findByExternalReference(externalReference);
        }
        if (operation.isEmpty() && providerReference != null && !providerReference.isBlank()) {
            operation = paymentOperationRepository.findByProviderReference(providerReference);
        }
        return operation.map(PaymentOperation::getPublicToken);
    }

    @Transactional
    public void saveAll(List<PaymentOperation> operations) {
        paymentOperationRepository.saveAll(operations);
    }

    /**
     * Con clave de idempotencia, repetir el mismo pedido (reintento tras un arranque lento) devuelve el cobro ya creado.
     * Si llegan dos a la vez, el indice unico deja pasar uno solo y el otro responde 409.
     */
    private PaymentOperation createOperation(PaymentFlowType flowType, CreatePaymentRequest original, String rawIdempotencyKey) {
        String idempotencyKey = rawIdempotencyKey == null || rawIdempotencyKey.isBlank() ? null : rawIdempotencyKey.trim();
        if (idempotencyKey != null) {
            if (idempotencyKey.length() > 80) {
                throw new IllegalArgumentException("Idempotency-Key demasiado larga");
            }
            Optional<PaymentOperation> existing = paymentOperationRepository.findByTeacherIdAndIdempotencyKey(original.teacherId(), idempotencyKey);
            if (existing.isPresent()) {
                return requireSameRequest(existing.get(), flowType, original);
            }
        }
        String currency = normalizeCurrency(original.currency());
        CreatePaymentRequest request = new CreatePaymentRequest(original.teacherId(), original.provider(), original.description(), original.amount(), currency,
            original.payerEmail(), original.studentUserId(), original.courseId());
        TeacherProfile teacher = teacherProfileRepository.findById(request.teacherId())
            .orElseThrow(() -> new IllegalArgumentException("Teacher no encontrado: " + request.teacherId()));

        User teacherUser = teacher.getUser();
        Long tenantId = teacherUser.getTenant().getId();

        if (request.studentUserId() != null) {
            User student = userRepository.findById(request.studentUserId())
                .orElseThrow(() -> new IllegalArgumentException("Alumno/paciente no encontrado"));
            if (!student.getTenant().getId().equals(tenantId)) {
                throw new IllegalArgumentException("Alumno/paciente fuera del tenant");
            }
            if (student.getRole() != UserRole.STUDENT) {
                throw new IllegalArgumentException("El usuario seleccionado no es alumno/paciente");
            }
        }

        if (request.courseId() != null) {
            Course course = courseRepository.findById(request.courseId())
                .orElseThrow(() -> new IllegalArgumentException("Curso no encontrado"));
            if (!course.getTenant().getId().equals(tenantId)) {
                throw new IllegalArgumentException("Curso fuera del tenant");
            }
            if (!course.getTeacher().getId().equals(teacherUser.getId())) {
                throw new IllegalArgumentException("Curso fuera del profesor seleccionado");
            }
        }

        BigDecimal processingFee = feeFromBps(request.amount(), normalizeBps(teacherUser.getTenant(), true));
        BigDecimal advancedFee = teacherUser.getTenant().getRecoveryAutomationEnabled() != null && teacherUser.getTenant().getRecoveryAutomationEnabled()
            ? feeFromBps(request.amount(), normalizeBps(teacherUser.getTenant(), false))
            : BigDecimal.ZERO;
        // Mercado Pago solo acepta marketplace_fee con el token OAuth de la aplicacion marketplace de MiCuota, y no en
        // las suscripciones (preapproval).
        BigDecimal marketplaceFee = teacher.isMpOauthConnected() && flowType != PaymentFlowType.SUBSCRIPTION
            && processingFee.add(advancedFee).signum() > 0 ? processingFee.add(advancedFee) : null;

        TeacherProviderCredentials credentials = new TeacherProviderCredentials(
            teacher.getMpAccessToken(),
            teacher.getMpPublicKey(),
            teacher.getPrometeoApiKey(),
            teacher.getWooCommerceApiKey(),
            teacher.getTransferAlias(),
            teacher.getTransferBankName(),
            marketplaceFee
        );
        ProviderSelection selection = resolveCheckout(flowType, request, credentials, tenantId, teacher.getId());

        PaymentOperation operation = new PaymentOperation();
        operation.setTeacherId(request.teacherId());
        operation.setProvider(selection.provider());
        operation.setFlowType(flowType);
        operation.setStudentUserId(request.studentUserId());
        operation.setCourseId(request.courseId());
        operation.setAmount(request.amount());
        // Si a Mercado Pago no se le pide la comision nadie la cobra (manual, suscripcion, token pegado a mano): tampoco se
        // le descuenta al profesional ni se cuenta como ingreso.
        boolean feeRequested = selection.provider() == PaymentProviderType.MERCADOPAGO && marketplaceFee != null;
        if (!feeRequested) {
            processingFee = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            advancedFee = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal netAmount = request.amount().subtract(processingFee).subtract(advancedFee).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        operation.setProcessingFeeAmount(processingFee);
        operation.setAdvancedFeatureFeeAmount(advancedFee);
        operation.setNetAmountForTeacher(netAmount);
        operation.setMarketplaceFeeAmount(feeRequested ? marketplaceFee : null);
        operation.setIdempotencyKey(idempotencyKey);
        operation.setCurrency(request.currency());
        operation.setDescription(request.description());
        operation.setCheckoutUrl(selection.result().checkoutUrl());
        operation.setProviderReference(selection.result().providerReference());
        operation.setExternalReference(selection.result().externalReference());
        operation.setRawResponse(selection.rawResponse());
        operation.setStatus(OperationStatus.CREATED);
        OffsetDateTime now = OffsetDateTime.now();
        operation.setCreatedAt(now);
        operation.setRetryCount(0);
        operation.setFailureReason(null);
        operation.setNextRetryAt(now.plus(24, ChronoUnit.HOURS));
        operation.setLastReminderAt(null);
        operation.setDueAt(now.plus(7, ChronoUnit.DAYS));
        operation.setReconciliationStatus("PENDING");
        operation.setLastReconciledAt(null);

        PaymentOperation saved = paymentOperationRepository.save(operation);
        if (selection.provider() == PaymentProviderType.MANUAL) {
            saved.setCheckoutUrl(publicPaymentUrl(saved));
            saved = paymentOperationRepository.save(saved);
        }
        paymentEventService.recordPaymentCreated(saved, selection.rawResponse());
        String normalizedPayerEmail = request.payerEmail() == null ? null : request.payerEmail().trim().toLowerCase(Locale.ROOT);
        paymentNotificationService.sendPaymentCreatedEmail(normalizedPayerEmail, teacher.getDisplayName(), saved);
        if (normalizedPayerEmail != null && !normalizedPayerEmail.isBlank()) {
            paymentEventService.recordPaymentLinkSent(saved, "{\"channel\":\"email\",\"payerEmail\":\"" + escapeJson(normalizedPayerEmail) + "\"}");
        }
        saasMetricsService.recordPaymentCreated(selection.provider(), flowType, request.amount());
        return saved;
    }

    private static PaymentOperation requireSameRequest(PaymentOperation existing, PaymentFlowType flowType, CreatePaymentRequest request) {
        boolean same = existing.getFlowType() == flowType
            && existing.getAmount().compareTo(request.amount()) == 0
            && existing.getCurrency().equalsIgnoreCase(request.currency().trim())
            && existing.getDescription().equals(request.description())
            && Objects.equals(existing.getStudentUserId(), request.studentUserId());
        if (!same) {
            throw new IllegalArgumentException("Esa Idempotency-Key ya se uso para otro cobro");
        }
        return existing;
    }

    /** La moneda siempre la elige quien cobra: no hay moneda por defecto ni conversiones. */
    private static String normalizeCurrency(String currency) {
        String normalized = currency == null ? "" : currency.trim().toUpperCase(Locale.ROOT);
        if (!SUPPORTED_CURRENCIES.contains(normalized)) {
            throw new IllegalArgumentException("Moneda invalida: usa " + String.join(", ", SUPPORTED_CURRENCIES));
        }
        return normalized;
    }

    private ProviderSelection resolveCheckout(
        PaymentFlowType flowType,
        CreatePaymentRequest request,
        TeacherProviderCredentials credentials,
        Long tenantId,
        Long teacherProfileId
    ) {
        PaymentProviderType requestedProvider = request.provider();
        List<PaymentProviderType> providerChain = buildProviderChain(requestedProvider);
        Map<PaymentProviderType, String> failures = new LinkedHashMap<>();

        for (PaymentProviderType candidate : providerChain) {
            PaymentProviderGateway gateway = gateways.get(candidate);
            if (gateway == null) {
                failures.put(candidate, "Proveedor no soportado");
                continue;
            }

            try {
                ProviderCheckoutResult result = gateway.createCheckout(
                    flowType,
                    new CreatePaymentRequest(
                        request.teacherId(),
                        candidate,
                        request.description(),
                        request.amount(),
                        request.currency(),
                        request.payerEmail(),
                        request.studentUserId(),
                        request.courseId()
                    ),
                    credentials,
                    appBaseUrl
                );
                if (requestedProvider == null) {
                    log.info("Payment provider auto-selected tenantId={} teacherProfileId={} provider={}", tenantId, teacherProfileId, candidate);
                } else if (candidate != requestedProvider) {
                    log.warn(
                        "Payment provider fallback used tenantId={} teacherProfileId={} requested={} fallback={} failures={}",
                        tenantId,
                        teacherProfileId,
                        requestedProvider,
                        candidate,
                        failures
                    );
                }
                return new ProviderSelection(candidate, result, wrapRawResponse(requestedProvider, candidate, failures, result.rawResponse()));
            } catch (TestModeViolationException exception) {
                // El modo prueba se informa tal cual: no es una falla del proveedor ni hay que probar otro.
                throw exception;
            } catch (RuntimeException exception) {
                failures.put(candidate, exception.getMessage());
            }
        }

        throw new IllegalStateException("No se pudo generar el link de cobro. " + formatFailures(failures));
    }

    private List<PaymentProviderType> buildProviderChain(PaymentProviderType requestedProvider) {
        PaymentProviderType defaultProvider = parseProvider(defaultProviderName, PaymentProviderType.PROMETEO);
        PaymentProviderType fallbackProvider = parseProvider(fallbackProviderName, PaymentProviderType.MERCADOPAGO);
        List<PaymentProviderType> chain = new ArrayList<>();

        if (requestedProvider != null) {
            chain.add(requestedProvider);
            if (requestedProvider == defaultProvider && fallbackProvider != requestedProvider) {
                chain.add(fallbackProvider);
            }
            return chain;
        }

        chain.add(defaultProvider);
        if (fallbackProvider != defaultProvider) {
            chain.add(fallbackProvider);
        }
        return chain;
    }

    private PaymentProviderType parseProvider(String value, PaymentProviderType fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            return PaymentProviderType.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            return fallback;
        }
    }

    private String wrapRawResponse(
        PaymentProviderType requestedProvider,
        PaymentProviderType resolvedProvider,
        Map<PaymentProviderType, String> failures,
        String providerRawResponse
    ) {
        StringBuilder raw = new StringBuilder();
        raw.append("{\"requestedProvider\":\"")
            .append(requestedProvider == null ? "AUTO" : requestedProvider.name())
            .append("\",\"resolvedProvider\":\"")
            .append(resolvedProvider.name())
            .append("\",\"fallbackUsed\":")
            .append(requestedProvider != null && requestedProvider != resolvedProvider)
            .append(",\"attemptFailures\":{");

        int index = 0;
        for (Map.Entry<PaymentProviderType, String> entry : failures.entrySet()) {
            if (index++ > 0) {
                raw.append(',');
            }
            raw.append('"')
                .append(entry.getKey().name())
                .append("\":\"")
                .append(escapeJson(entry.getValue()))
                .append('"');
        }

        raw.append("},\"providerResponse\":")
            .append(providerRawResponse == null || providerRawResponse.isBlank() ? "null" : providerRawResponse)
            .append('}');
        return raw.toString();
    }

    private String formatFailures(Map<PaymentProviderType, String> failures) {
        if (failures.isEmpty()) {
            return "No hay proveedores disponibles.";
        }
        return failures.entrySet().stream()
            .map(entry -> entry.getKey().name() + ": " + entry.getValue())
            .reduce((left, right) -> left + " | " + right)
            .orElse("No hay proveedores disponibles.");
    }

    private String escapeJson(String value) {
        if (value == null) {
            return "";
        }
        return value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"");
    }

    /**
     * Guarda en rawResponse la respuesta de creacion mas el ultimo evento: {"creation":...,"lastEvent":...}.
     * Antes se anidaba {"previous":...,"event":...} sin limite; el historial completo de webhooks vive en payment_events.
     */
    void appendRawResponseEvent(PaymentOperation operation, String rawResponseEvent) {
        if (rawResponseEvent == null || rawResponseEvent.isBlank()) {
            return;
        }

        String creation = extractCreationResponse(operation.getRawResponse());
        StringBuilder raw = new StringBuilder();
        raw.append("{\"creation\":")
            .append(asJsonValue(creation))
            .append(",\"lastEvent\":")
            .append(asJsonValue(rawResponseEvent))
            .append('}');
        operation.setRawResponse(raw.toString());
    }

    private String extractCreationResponse(String current) {
        if (current == null || current.isBlank()) {
            return null;
        }
        try {
            JsonNode node = RAW_JSON.readTree(current);
            if (node.isObject() && node.has("creation") && node.has("lastEvent")) {
                return RAW_JSON.writeValueAsString(node.get("creation"));
            }
            // Formato legado: desanidar {"previous":{"previous":...,"event":...},"event":...} hasta la respuesta original.
            boolean legacy = false;
            while (node.isObject() && node.has("previous") && node.has("event") && node.size() == 2) {
                node = node.get("previous");
                legacy = true;
            }
            return legacy ? (node.isNull() ? null : RAW_JSON.writeValueAsString(node)) : current;
        } catch (JsonProcessingException exception) {
            return current;
        }
    }

    private String asJsonValue(String value) {
        if (value == null || value.isBlank()) {
            return "null";
        }
        String trimmed = value.trim();
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            return trimmed;
        }
        return "\"" + escapeJson(value) + "\"";
    }

    private void recordWebhookEvent(PaymentOperation operation, String rawResponseEvent) {
        if (rawResponseEvent == null || rawResponseEvent.isBlank()) {
            return;
        }
        paymentEventService.recordWebhookReceived(operation, rawResponseEvent);
    }

    private void recordStatusEvent(
        PaymentOperation operation,
        OperationStatus previousStatus,
        OperationStatus nextStatus,
        String rawPayload
    ) {
        if (previousStatus == nextStatus) {
            return;
        }
        paymentEventService.recordStatusChanged(operation, previousStatus, nextStatus, rawPayload);
    }

    private Long resolveTeacherProfileIdByUserId(Long userId) {
        return teacherProfileRepository.findByUserId(userId)
            .map(TeacherProfile::getId)
            .orElseThrow(() -> new IllegalArgumentException("El usuario no tiene perfil profesional configurado"));
    }

    private List<Long> resolveTeacherProfileIdsForBackoffice(
        Long tenantId,
        Long userId,
        UserRole role,
        Long teacherUserId
    ) {
        if (role == UserRole.TEACHER) {
            return List.of(resolveTeacherProfileIdByUserId(userId));
        }
        if (role != UserRole.TENANT_ADMIN) {
            throw new IllegalArgumentException("Operacion permitida para TENANT_ADMIN o TEACHER");
        }
        if (teacherUserId != null) {
            return List.of(resolveTeacherProfileIdForTenant(tenantId, teacherUserId));
        }
        return teacherProfileRepository.findByUserTenantId(tenantId).stream()
            .map(TeacherProfile::getId)
            .toList();
    }

    private Long resolveTeacherProfileIdForBackofficeWrite(
        Long tenantId,
        Long userId,
        UserRole role,
        Long teacherUserId
    ) {
        if (role == UserRole.TEACHER) {
            return resolveTeacherProfileIdByUserId(userId);
        }
        if (role == UserRole.TENANT_ADMIN) {
            if (teacherUserId == null) {
                throw new IllegalArgumentException("Selecciona un profesor para crear el cobro");
            }
            return resolveTeacherProfileIdForTenant(tenantId, teacherUserId);
        }
        throw new IllegalArgumentException("Operacion permitida para TENANT_ADMIN o TEACHER");
    }

    private Long resolveTeacherProfileIdForTenant(Long tenantId, Long teacherUserId) {
        User teacherUser = userRepository.findById(teacherUserId)
            .orElseThrow(() -> new IllegalArgumentException("Profesor no encontrado"));
        if (!teacherUser.getTenant().getId().equals(tenantId)) {
            throw new IllegalArgumentException("Profesor fuera del tenant");
        }
        if (teacherUser.getRole() != UserRole.TEACHER) {
            throw new IllegalArgumentException("El usuario seleccionado no es profesor/profesional");
        }
        return teacherProfileRepository.findByUserId(teacherUserId)
            .map(TeacherProfile::getId)
            .orElseThrow(() -> new IllegalArgumentException("El profesor no tiene perfil profesional configurado"));
    }

    private int normalizeBps(Tenant tenant, boolean processingFee) {
        if (tenant == null) {
            return 0;
        }
        Integer configured = processingFee ? tenant.getTakeRateBps() : tenant.getAdvancedDunningFeeBps();
        if (configured == null || configured < 0) {
            return 0;
        }
        return configured;
    }

    private BigDecimal feeFromBps(BigDecimal amount, int bps) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0 || bps <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return amount
            .multiply(BigDecimal.valueOf(bps))
            .divide(BigDecimal.valueOf(10000), 2, RoundingMode.HALF_UP);
    }

    public String publicPaymentUrl(PaymentOperation operation) {
        return frontendBaseUrl + "/pago.html?c=" + operation.getPublicToken();
    }

    /** El profesional registra que le pagaron por fuera de Mercado Pago (transferencia, giro, efectivo). */
    @Transactional
    public PaymentOperation markPaidFromBackoffice(Long tenantId, Long userId, UserRole role, Long operationId, MarkPaymentPaidRequest request) {
        if (request.method() == PaidMethod.MERCADOPAGO) {
            throw new IllegalArgumentException("Los pagos por Mercado Pago se marcan solos");
        }
        PaymentOperation operation = requireBackofficeOperation(tenantId, userId, role, operationId);
        if (operation.getStatus() == OperationStatus.SUCCESS) {
            throw new IllegalArgumentException("Este cobro ya figura como pagado");
        }
        OperationStatus previous = operation.getStatus();
        applyStatusUpdate(operation, OperationStatus.SUCCESS, null);
        String note = request.note() == null || request.note().isBlank() ? null : request.note().trim();
        operation.setPaidMethod(request.method());
        operation.setPaidAt(operation.getUpdatedAt());
        operation.setPaidNote(note);
        PaymentOperation saved = paymentOperationRepository.save(operation);
        paymentEventService.recordStatusChanged(saved, previous, OperationStatus.SUCCESS,
            "{\"manual\":true,\"method\":\"" + request.method().name() + "\"" + (note == null ? "" : ",\"note\":\"" + escapeJson(note) + "\"") + "}");
        return saved;
    }

    /** Transferencia confirmada por el banco del cliente via Prometeo: se concilia sola, sin comision. */
    @Transactional
    public PaymentOperation markPaidByBankTransfer(Long operationId, String bankReference) {
        PaymentOperation operation = lockOperation(operationId);
        if (operation.getStatus() == OperationStatus.SUCCESS) {
            return operation;
        }
        OperationStatus previous = operation.getStatus();
        applyStatusUpdate(operation, OperationStatus.SUCCESS, null);
        operation.setPaidMethod(PaidMethod.TRANSFER);
        operation.setPaidAt(operation.getUpdatedAt());
        operation.setPaidNote("Transferencia desde su banco" + (bankReference == null ? "" : " · ref. " + bankReference));
        PaymentOperation saved = paymentOperationRepository.save(operation);
        paymentEventService.recordStatusChanged(saved, previous, OperationStatus.SUCCESS,
            "{\"bank\":true,\"method\":\"TRANSFER\"" + (bankReference == null ? "" : ",\"reference\":\"" + escapeJson(bankReference) + "\"") + "}");
        return saved;
    }

    /** Anota la primera vez que el profesional compartio el link. Mide el embudo; no cambia el cobro. */
    @Transactional
    public void markSharedFromBackoffice(Long tenantId, Long userId, UserRole role, Long operationId) {
        paymentOperationRepository.markShared(requireBackofficeOperation(tenantId, userId, role, operationId).getId());
    }

    /** Deshace un "ya me pago" marcado a mano (por ejemplo, si se marco el cobro equivocado). */
    @Transactional
    public PaymentOperation markUnpaidFromBackoffice(Long tenantId, Long userId, UserRole role, Long operationId) {
        PaymentOperation operation = requireBackofficeOperation(tenantId, userId, role, operationId);
        if (operation.getStatus() != OperationStatus.SUCCESS || operation.getPaidMethod() == null
            || operation.getPaidMethod() == PaidMethod.MERCADOPAGO) {
            throw new IllegalArgumentException("Solo se puede deshacer un pago marcado a mano");
        }
        applyStatusUpdate(operation, OperationStatus.CREATED, null);
        operation.setPaidMethod(null);
        operation.setPaidAt(null);
        operation.setPaidNote(null);
        PaymentOperation saved = paymentOperationRepository.save(operation);
        paymentEventService.recordStatusChanged(saved, OperationStatus.SUCCESS, OperationStatus.CREATED, "{\"manual\":true,\"undo\":true}");
        return saved;
    }

    /** Perfiles profesionales que la sesion puede ver (el propio, o los del tenant para un TENANT_ADMIN). */
    @Transactional(readOnly = true)
    public List<Long> teacherProfileIdsForBackoffice(Long tenantId, Long userId, UserRole role) {
        return resolveTeacherProfileIdsForBackoffice(tenantId, userId, role, null);
    }

    @Transactional
    public PaymentOperation linkToRecurringCharge(Long operationId, Long recurringChargeId) {
        PaymentOperation operation = paymentOperationRepository.findById(operationId)
            .orElseThrow(() -> new IllegalArgumentException("Operacion no encontrada"));
        operation.setRecurringChargeId(recurringChargeId);
        return paymentOperationRepository.save(operation);
    }

    private PaymentOperation requireBackofficeOperation(Long tenantId, Long userId, UserRole role, Long operationId) {
        PaymentOperation operation = paymentOperationRepository.findByIdForUpdate(operationId)
            .orElseThrow(() -> new IllegalArgumentException("Operacion no encontrada"));
        if (!resolveTeacherProfileIdsForBackoffice(tenantId, userId, role, null).contains(operation.getTeacherId())) {
            throw new IllegalArgumentException("Operacion no encontrada");
        }
        return operation;
    }

    private void applyStatusUpdate(PaymentOperation operation, OperationStatus status, String failureReason) {
        OffsetDateTime now = OffsetDateTime.now();
        operation.setStatus(status);
        operation.setUpdatedAt(now);

        if (status == OperationStatus.SUCCESS) {
            operation.setFailureReason(null);
            operation.setNextRetryAt(null);
            operation.setReconciliationStatus(operation.getReconciliationDetail() == null ? "MATCHED" : "MISMATCH");
            if (operation.getPaidMethod() == null && operation.getProvider() == PaymentProviderType.MERCADOPAGO) {
                operation.setPaidMethod(PaidMethod.MERCADOPAGO);
                operation.setPaidAt(now);
            }
            return;
        }

        if (status == OperationStatus.FAILURE) {
            int currentAttempts = operation.getRetryCount() == null ? 0 : operation.getRetryCount();
            int nextAttempts = currentAttempts + 1;
            operation.setRetryCount(nextAttempts);
            operation.setFailureReason(failureReason == null || failureReason.isBlank() ? "PROCESSOR_DECLINED" : failureReason);
            operation.setNextRetryAt(nextRetryAtFor(nextAttempts, now));
            operation.setReconciliationStatus(operation.getReconciliationDetail() == null ? "PENDING" : "MISMATCH");
            return;
        }

        operation.setNextRetryAt(now.plus(24, ChronoUnit.HOURS));
        operation.setReconciliationStatus("PENDING");
    }

    private OffsetDateTime nextRetryAtFor(int retryCount, OffsetDateTime now) {
        if (retryCount <= 1) {
            return now.plus(30, ChronoUnit.MINUTES);
        }
        if (retryCount == 2) {
            return now.plus(6, ChronoUnit.HOURS);
        }
        return now.plus(24, ChronoUnit.HOURS);
    }

    private String buildHealthRecommendation(long overdue, long failed, long mismatches, long pending) {
        if (mismatches > 0) {
            return "Hay descalces de reconciliacion. Revisa webhook y estados de provider antes de escalar cobros.";
        }
        if (overdue > 0) {
            return "Prioriza recupero de mora hoy con recordatorio directo y link embebido en WhatsApp.";
        }
        if (failed > 0) {
            return "Activa reintentos y mensaje por motivo de fallo para aumentar recupero semanal.";
        }
        if (pending > 0) {
            return "Tienes cobros sin cierre. Comparte QR/link del ultimo cobro para acelerar conversion.";
        }
        return "Salud estable. Sigue optimizando conversion en checkout embebido de un paso.";
    }

    private record ProviderSelection(
        PaymentProviderType provider,
        ProviderCheckoutResult result,
        String rawResponse
    ) {
    }

    /** Cobro y credencial para una notificacion de Mercado Pago, por la referencia que MiCuota puso en notification_url. */
    @Transactional(readOnly = true)
    public Optional<MercadoPagoWebhookTarget> mercadoPagoWebhookTarget(String externalReference, String providerReference) {
        Optional<PaymentOperation> operation = Optional.empty();
        if (externalReference != null && !externalReference.isBlank()) {
            operation = paymentOperationRepository.findByExternalReference(externalReference);
        }
        if (operation.isEmpty() && providerReference != null && !providerReference.isBlank()) {
            operation = paymentOperationRepository.findByProviderReference(providerReference);
        }
        return operation.flatMap(payment -> teacherProfileRepository.findById(payment.getTeacherId())
            .map(TeacherProfile::getMpAccessToken)
            .filter(credential -> !credential.isBlank())
            .map(credential -> new MercadoPagoWebhookTarget(payment.getId(), payment.getExternalReference(), credential)));
    }
}
