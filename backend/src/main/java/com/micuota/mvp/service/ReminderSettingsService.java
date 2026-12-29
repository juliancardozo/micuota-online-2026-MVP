package com.micuota.mvp.service;

import com.micuota.mvp.domain.PaymentOperation;
import com.micuota.mvp.domain.ReminderMutedBy;
import com.micuota.mvp.domain.TeacherProfile;
import com.micuota.mvp.domain.UserRole;
import com.micuota.mvp.repository.PaymentOperationRepository;
import com.micuota.mvp.repository.TeacherProfileRepository;
import java.time.OffsetDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Que recordatorios por mail quiere mandar cada profesional, y que cobros quedan sin recordatorios. */
@Service
public class ReminderSettingsService {

    private final TeacherProfileRepository teacherProfileRepository;
    private final PaymentOperationRepository paymentOperationRepository;
    private final PaymentService paymentService;

    public ReminderSettingsService(
        TeacherProfileRepository teacherProfileRepository,
        PaymentOperationRepository paymentOperationRepository,
        PaymentService paymentService
    ) {
        this.teacherProfileRepository = teacherProfileRepository;
        this.paymentOperationRepository = paymentOperationRepository;
        this.paymentService = paymentService;
    }

    @Transactional(readOnly = true)
    public ReminderSettingsView get(Long userId) {
        return toView(requireProfile(userId));
    }

    @Transactional
    public ReminderSettingsView update(Long userId, UpdateReminderSettingsRequest request) {
        if (request.enabled() && !request.overdue() && !request.pending() && !request.failed()) {
            throw new IllegalArgumentException("Elegi al menos un caso para avisar");
        }
        TeacherProfile profile = requireProfile(userId);
        OffsetDateTime now = OffsetDateTime.now();
        profile.setRemindersEnabled(request.enabled());
        profile.setReminderFrequency(request.frequency());
        profile.setRemindOverdue(request.overdue());
        profile.setRemindPending(request.pending());
        profile.setRemindFailed(request.failed());
        profile.setRemindOverdueSince(since(request.enabled() && request.overdue(), profile.getRemindOverdueSince(), now));
        profile.setRemindPendingSince(since(request.enabled() && request.pending(), profile.getRemindPendingSince(), now));
        profile.setRemindFailedSince(since(request.enabled() && request.failed(), profile.getRemindFailedSince(), now));
        return toView(teacherProfileRepository.save(profile));
    }

    @Transactional
    public PaymentOperation muteFromBackoffice(Long tenantId, Long userId, UserRole role, Long operationId) {
        PaymentOperation operation = requireOperation(tenantId, userId, role, operationId);
        if (operation.getRemindersMutedBy() == null) {
            operation.setRemindersMutedBy(ReminderMutedBy.PROFESSIONAL);
        }
        return paymentOperationRepository.save(operation);
    }

    @Transactional
    public PaymentOperation unmuteFromBackoffice(Long tenantId, Long userId, UserRole role, Long operationId) {
        PaymentOperation operation = requireOperation(tenantId, userId, role, operationId);
        if (operation.getRemindersMutedBy() == ReminderMutedBy.CLIENT) {
            throw new IllegalArgumentException("Tu cliente pidio no recibir recordatorios de este cobro");
        }
        operation.setRemindersMutedBy(null);
        return paymentOperationRepository.save(operation);
    }

    /** El cliente corta los recordatorios desde el mail. Su pedido prevalece sobre el del profesional. */
    @Transactional
    public void muteFromClient(String publicToken) {
        if (paymentOperationRepository.muteRemindersByClient(publicToken) == 0) {
            throw new IllegalArgumentException("Operacion no encontrada");
        }
    }

    // Conserva la fecha si el caso ya estaba activo; si se activa ahora, rige desde ahora.
    private static OffsetDateTime since(boolean active, OffsetDateTime current, OffsetDateTime now) {
        if (!active) {
            return null;
        }
        return current == null ? now : current;
    }

    private PaymentOperation requireOperation(Long tenantId, Long userId, UserRole role, Long operationId) {
        return paymentOperationRepository.findByIdForUpdate(operationId)
            .filter(operation -> paymentService.teacherProfileIdsForBackoffice(tenantId, userId, role).contains(operation.getTeacherId()))
            .orElseThrow(() -> new IllegalArgumentException("Operacion no encontrada"));
    }

    private TeacherProfile requireProfile(Long userId) {
        return teacherProfileRepository.findByUserId(userId)
            .orElseThrow(() -> new IllegalArgumentException("Perfil profesional no encontrado"));
    }

    private static ReminderSettingsView toView(TeacherProfile profile) {
        return new ReminderSettingsView(
            profile.isRemindersEnabled(),
            profile.getReminderFrequency(),
            profile.isRemindOverdue(),
            profile.isRemindPending(),
            profile.isRemindFailed(),
            PaymentRecoveryService.MAX_REMINDERS
        );
    }
}
