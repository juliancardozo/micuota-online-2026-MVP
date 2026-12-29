package com.micuota.mvp.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;

@Entity
@Table(name = "teacher_profiles")
public class TeacherProfile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Column(nullable = false)
    private String displayName;

    @Column(name = "mp_access_token")
    private String mpAccessToken;

    @Column(name = "mp_public_key")
    private String mpPublicKey;

    @Column(name = "wc_api_key")
    private String wooCommerceApiKey;

    @Column(name = "prometeo_api_key")
    private String prometeoApiKey;

    @Column(name = "transfer_alias")
    private String transferAlias;

    @Column(name = "transfer_bank_name")
    private String transferBankName;

    @Column(name = "transfer_account_number", length = 64)
    private String transferAccountNumber;

    @Column(name = "transfer_account_holder", length = 120)
    private String transferAccountHolder;

    // Texto libre para efectivo, giro u otras formas de pago (por ejemplo "Giro por Abitab a nombre de ...").
    @Column(name = "other_payment_instructions", length = 500)
    private String otherPaymentInstructions;

    // Conexion por OAuth de la aplicacion marketplace de MiCuota: solo asi se puede cobrar comision (marketplace_fee).
    @Column(name = "mp_oauth_connected", nullable = false)
    private boolean mpOauthConnected;

    @Column(name = "mp_refresh_token")
    private String mpRefreshToken;

    @Column(name = "mp_user_id", length = 64)
    private String mpUserId;

    @Column(name = "mp_token_expires_at")
    private OffsetDateTime mpTokenExpiresAt;

    // Recordatorios por mail a los clientes: apagados hasta que el profesional los active.
    @Column(name = "reminders_enabled", nullable = false)
    private boolean remindersEnabled;

    @Enumerated(EnumType.STRING)
    @Column(name = "reminder_frequency", nullable = false, length = 20)
    private ReminderFrequency reminderFrequency = ReminderFrequency.EVERY_3_DAYS;

    @Column(name = "remind_overdue", nullable = false)
    private boolean remindOverdue = true;

    @Column(name = "remind_pending", nullable = false)
    private boolean remindPending;

    @Column(name = "remind_failed", nullable = false)
    private boolean remindFailed;

    // Desde cuando rige cada caso; null si no esta activo. Lo anterior a esa fecha no dispara mails.
    @Column(name = "remind_overdue_since")
    private OffsetDateTime remindOverdueSince;

    @Column(name = "remind_pending_since")
    private OffsetDateTime remindPendingSince;

    @Column(name = "remind_failed_since")
    private OffsetDateTime remindFailedSince;

    public Long getId() {
        return id;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public String getMpAccessToken() {
        return mpAccessToken;
    }

    public void setMpAccessToken(String mpAccessToken) {
        this.mpAccessToken = mpAccessToken;
    }

    public String getMpPublicKey() {
        return mpPublicKey;
    }

    public void setMpPublicKey(String mpPublicKey) {
        this.mpPublicKey = mpPublicKey;
    }

    public String getWooCommerceApiKey() {
        return wooCommerceApiKey;
    }

    public void setWooCommerceApiKey(String wooCommerceApiKey) {
        this.wooCommerceApiKey = wooCommerceApiKey;
    }

    public String getPrometeoApiKey() {
        return prometeoApiKey;
    }

    public void setPrometeoApiKey(String prometeoApiKey) {
        this.prometeoApiKey = prometeoApiKey;
    }

    public String getTransferAlias() {
        return transferAlias;
    }

    public void setTransferAlias(String transferAlias) {
        this.transferAlias = transferAlias;
    }

    public String getTransferBankName() {
        return transferBankName;
    }

    public void setTransferBankName(String transferBankName) {
        this.transferBankName = transferBankName;
    }

    public boolean isMpOauthConnected() {
        return mpOauthConnected;
    }

    public void setMpOauthConnected(boolean mpOauthConnected) {
        this.mpOauthConnected = mpOauthConnected;
    }

    public String getMpRefreshToken() {
        return mpRefreshToken;
    }

    public void setMpRefreshToken(String mpRefreshToken) {
        this.mpRefreshToken = mpRefreshToken;
    }

    public String getMpUserId() {
        return mpUserId;
    }

    public void setMpUserId(String mpUserId) {
        this.mpUserId = mpUserId;
    }

    public OffsetDateTime getMpTokenExpiresAt() {
        return mpTokenExpiresAt;
    }

    public void setMpTokenExpiresAt(OffsetDateTime mpTokenExpiresAt) {
        this.mpTokenExpiresAt = mpTokenExpiresAt;
    }

    public String getTransferAccountNumber() {
        return transferAccountNumber;
    }

    public void setTransferAccountNumber(String transferAccountNumber) {
        this.transferAccountNumber = transferAccountNumber;
    }

    public String getTransferAccountHolder() {
        return transferAccountHolder;
    }

    public void setTransferAccountHolder(String transferAccountHolder) {
        this.transferAccountHolder = transferAccountHolder;
    }

    public String getOtherPaymentInstructions() {
        return otherPaymentInstructions;
    }

    public void setOtherPaymentInstructions(String otherPaymentInstructions) {
        this.otherPaymentInstructions = otherPaymentInstructions;
    }

    public boolean isRemindersEnabled() {
        return remindersEnabled;
    }

    public void setRemindersEnabled(boolean remindersEnabled) {
        this.remindersEnabled = remindersEnabled;
    }

    public ReminderFrequency getReminderFrequency() {
        return reminderFrequency;
    }

    public void setReminderFrequency(ReminderFrequency reminderFrequency) {
        this.reminderFrequency = reminderFrequency;
    }

    public boolean isRemindOverdue() {
        return remindOverdue;
    }

    public void setRemindOverdue(boolean remindOverdue) {
        this.remindOverdue = remindOverdue;
    }

    public boolean isRemindPending() {
        return remindPending;
    }

    public void setRemindPending(boolean remindPending) {
        this.remindPending = remindPending;
    }

    public boolean isRemindFailed() {
        return remindFailed;
    }

    public void setRemindFailed(boolean remindFailed) {
        this.remindFailed = remindFailed;
    }

    public OffsetDateTime getRemindOverdueSince() {
        return remindOverdueSince;
    }

    public void setRemindOverdueSince(OffsetDateTime remindOverdueSince) {
        this.remindOverdueSince = remindOverdueSince;
    }

    public OffsetDateTime getRemindPendingSince() {
        return remindPendingSince;
    }

    public void setRemindPendingSince(OffsetDateTime remindPendingSince) {
        this.remindPendingSince = remindPendingSince;
    }

    public OffsetDateTime getRemindFailedSince() {
        return remindFailedSince;
    }

    public void setRemindFailedSince(OffsetDateTime remindFailedSince) {
        this.remindFailedSince = remindFailedSince;
    }
}
