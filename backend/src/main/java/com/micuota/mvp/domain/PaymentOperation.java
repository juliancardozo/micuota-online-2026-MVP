package com.micuota.mvp.domain;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.DynamicUpdate;

@Entity
@DynamicUpdate
@Table(name = "payment_operations")
public class PaymentOperation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long teacherId;

    @Column
    private Long studentUserId;

    @Column
    private Long courseId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentProviderType provider;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentFlowType flowType;

    @Column(nullable = false)
    private BigDecimal amount;

    @Column(nullable = false)
    private BigDecimal processingFeeAmount;

    @Column(nullable = false)
    private BigDecimal advancedFeatureFeeAmount;

    @Column(nullable = false)
    private BigDecimal netAmountForTeacher;

    @Column(nullable = false, length = 12)
    private String currency;

    @Column(nullable = false)
    private String description;

    @Column(nullable = false)
    private String checkoutUrl;

    @Column(nullable = false)
    private String providerReference;

    @Column
    private String externalReference;

    // Datos reales del pago en Mercado Pago (GET /v1/payments/{id}); null hasta que llega un pago.
    @Column(length = 64)
    private String mpPaymentId;

    @Column(precision = 19, scale = 2)
    private BigDecimal mpFeeAmount;

    @Column(precision = 19, scale = 2)
    private BigDecimal mpNetReceivedAmount;

    // Comision de MiCuota pedida a Mercado Pago como marketplace_fee; null si el cobro no la lleva.
    @Column(precision = 19, scale = 2)
    private BigDecimal marketplaceFeeAmount;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private PaidMethod paidMethod;

    @Column
    private OffsetDateTime paidAt;

    @Column(length = 300)
    private String paidNote;

    // Cobro generado por un cobro mensual sin Mercado Pago (RecurringCharge).
    @Column
    private Long recurringChargeId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OperationStatus status;

    // Respuesta cruda del proveedor: puede tener datos del pagador, no sale por la API.
    @JsonIgnore
    @Column(nullable = false, columnDefinition = "TEXT")
    private String rawResponse;

    // Identificador del link de pago. No es el id para que nadie pueda recorrer cobros ajenos sumando uno.
    @Column(length = 64)
    private String publicToken;

    @JsonIgnore
    @Column(length = 80)
    private String idempotencyKey;

    // Motivo de revision (ReconciliationIssue) mas el id del pago; null si no hay nada que revisar.
    @Column(length = 120)
    private String reconciliationDetail;

    // Comision de MiCuota que Mercado Pago informa como efectivamente cobrada (fee_details application_fee).
    @Column(precision = 19, scale = 2)
    private BigDecimal mpApplicationFeeAmount;

    @Column(precision = 19, scale = 2)
    private BigDecimal mpRefundedAmount;

    @JsonIgnore
    @Column
    private OffsetDateTime mpLastUpdatedAt;

    @PrePersist
    void ensurePublicToken() {
        if (publicToken == null) {
            publicToken = UUID.randomUUID().toString().replace("-", "");
        }
    }

    @Column(nullable = false)
    private OffsetDateTime createdAt;

    @Column
    private OffsetDateTime updatedAt;

    @Column(nullable = false)
    private Integer retryCount;

    @Column(length = 120)
    private String failureReason;

    @Column
    private OffsetDateTime nextRetryAt;

    @Column
    private OffsetDateTime lastReminderAt;

    // Recordatorios por mail ya enviados; retryCount cuenta otra cosa (rechazos del procesador).
    @Column(nullable = false)
    private int reminderCount;

    // Quien corto los recordatorios de este cobro; null si nadie.
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private ReminderMutedBy remindersMutedBy;

    @Column
    private OffsetDateTime dueAt;

    @Column(nullable = false, length = 40)
    private String reconciliationStatus;

    @Column
    private OffsetDateTime lastReconciledAt;

    public Long getId() {
        return id;
    }

    public Long getTeacherId() {
        return teacherId;
    }

    public void setTeacherId(Long teacherId) {
        this.teacherId = teacherId;
    }

    public PaymentProviderType getProvider() {
        return provider;
    }

    public Long getStudentUserId() {
        return studentUserId;
    }

    public void setStudentUserId(Long studentUserId) {
        this.studentUserId = studentUserId;
    }

    public Long getCourseId() {
        return courseId;
    }

    public void setCourseId(Long courseId) {
        this.courseId = courseId;
    }

    public void setProvider(PaymentProviderType provider) {
        this.provider = provider;
    }

    public PaymentFlowType getFlowType() {
        return flowType;
    }

    public void setFlowType(PaymentFlowType flowType) {
        this.flowType = flowType;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public BigDecimal getProcessingFeeAmount() {
        return processingFeeAmount;
    }

    public void setProcessingFeeAmount(BigDecimal processingFeeAmount) {
        this.processingFeeAmount = processingFeeAmount;
    }

    public BigDecimal getAdvancedFeatureFeeAmount() {
        return advancedFeatureFeeAmount;
    }

    public void setAdvancedFeatureFeeAmount(BigDecimal advancedFeatureFeeAmount) {
        this.advancedFeatureFeeAmount = advancedFeatureFeeAmount;
    }

    public BigDecimal getNetAmountForTeacher() {
        return netAmountForTeacher;
    }

    public void setNetAmountForTeacher(BigDecimal netAmountForTeacher) {
        this.netAmountForTeacher = netAmountForTeacher;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getCheckoutUrl() {
        return checkoutUrl;
    }

    public void setCheckoutUrl(String checkoutUrl) {
        this.checkoutUrl = checkoutUrl;
    }

    public String getProviderReference() {
        return providerReference;
    }

    public void setProviderReference(String providerReference) {
        this.providerReference = providerReference;
    }

    public String getExternalReference() {
        return externalReference;
    }

    public void setExternalReference(String externalReference) {
        this.externalReference = externalReference;
    }

    public String getMpPaymentId() {
        return mpPaymentId;
    }

    public void setMpPaymentId(String mpPaymentId) {
        this.mpPaymentId = mpPaymentId;
    }

    public BigDecimal getMpFeeAmount() {
        return mpFeeAmount;
    }

    public void setMpFeeAmount(BigDecimal mpFeeAmount) {
        this.mpFeeAmount = mpFeeAmount;
    }

    public BigDecimal getMpNetReceivedAmount() {
        return mpNetReceivedAmount;
    }

    public void setMpNetReceivedAmount(BigDecimal mpNetReceivedAmount) {
        this.mpNetReceivedAmount = mpNetReceivedAmount;
    }

    public BigDecimal getMarketplaceFeeAmount() {
        return marketplaceFeeAmount;
    }

    public void setMarketplaceFeeAmount(BigDecimal marketplaceFeeAmount) {
        this.marketplaceFeeAmount = marketplaceFeeAmount;
    }

    public PaidMethod getPaidMethod() {
        return paidMethod;
    }

    public void setPaidMethod(PaidMethod paidMethod) {
        this.paidMethod = paidMethod;
    }

    public OffsetDateTime getPaidAt() {
        return paidAt;
    }

    public void setPaidAt(OffsetDateTime paidAt) {
        this.paidAt = paidAt;
    }

    public String getPaidNote() {
        return paidNote;
    }

    public void setPaidNote(String paidNote) {
        this.paidNote = paidNote;
    }

    public Long getRecurringChargeId() {
        return recurringChargeId;
    }

    public void setRecurringChargeId(Long recurringChargeId) {
        this.recurringChargeId = recurringChargeId;
    }

    public OperationStatus getStatus() {
        return status;
    }

    public void setStatus(OperationStatus status) {
        this.status = status;
    }

    public String getRawResponse() {
        return rawResponse;
    }

    public void setRawResponse(String rawResponse) {
        this.rawResponse = rawResponse;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(OffsetDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(OffsetDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }

    public Integer getRetryCount() {
        return retryCount;
    }

    public void setRetryCount(Integer retryCount) {
        this.retryCount = retryCount;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public void setFailureReason(String failureReason) {
        this.failureReason = failureReason;
    }

    public OffsetDateTime getNextRetryAt() {
        return nextRetryAt;
    }

    public void setNextRetryAt(OffsetDateTime nextRetryAt) {
        this.nextRetryAt = nextRetryAt;
    }

    public OffsetDateTime getLastReminderAt() {
        return lastReminderAt;
    }

    public void setLastReminderAt(OffsetDateTime lastReminderAt) {
        this.lastReminderAt = lastReminderAt;
    }

    public OffsetDateTime getDueAt() {
        return dueAt;
    }

    public void setDueAt(OffsetDateTime dueAt) {
        this.dueAt = dueAt;
    }

    public String getReconciliationStatus() {
        return reconciliationStatus;
    }

    public void setReconciliationStatus(String reconciliationStatus) {
        this.reconciliationStatus = reconciliationStatus;
    }

    public OffsetDateTime getLastReconciledAt() {
        return lastReconciledAt;
    }

    public void setLastReconciledAt(OffsetDateTime lastReconciledAt) {
        this.lastReconciledAt = lastReconciledAt;
    }

    public String getPublicToken() {
        return publicToken;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public void setIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
    }

    public String getReconciliationDetail() {
        return reconciliationDetail;
    }

    public void setReconciliationDetail(String reconciliationDetail) {
        this.reconciliationDetail = reconciliationDetail;
    }

    public BigDecimal getMpApplicationFeeAmount() {
        return mpApplicationFeeAmount;
    }

    public void setMpApplicationFeeAmount(BigDecimal mpApplicationFeeAmount) {
        this.mpApplicationFeeAmount = mpApplicationFeeAmount;
    }

    public BigDecimal getMpRefundedAmount() {
        return mpRefundedAmount;
    }

    public void setMpRefundedAmount(BigDecimal mpRefundedAmount) {
        this.mpRefundedAmount = mpRefundedAmount;
    }

    public OffsetDateTime getMpLastUpdatedAt() {
        return mpLastUpdatedAt;
    }

    public void setMpLastUpdatedAt(OffsetDateTime mpLastUpdatedAt) {
        this.mpLastUpdatedAt = mpLastUpdatedAt;
    }

    public int getReminderCount() {
        return reminderCount;
    }

    public void setReminderCount(int reminderCount) {
        this.reminderCount = reminderCount;
    }

    public ReminderMutedBy getRemindersMutedBy() {
        return remindersMutedBy;
    }

    public void setRemindersMutedBy(ReminderMutedBy remindersMutedBy) {
        this.remindersMutedBy = remindersMutedBy;
    }
}
