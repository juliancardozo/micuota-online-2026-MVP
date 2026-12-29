package com.micuota.mvp.service;

import com.micuota.mvp.domain.OperationStatus;
import com.micuota.mvp.domain.PaymentProviderType;
import com.micuota.mvp.domain.PaidMethod;
import com.micuota.mvp.domain.PaymentOperation;
import com.micuota.mvp.repository.PaymentOperationRepository;
import com.micuota.mvp.repository.TeacherProfileRepository;
import com.micuota.mvp.repository.UserRepository;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class PaymentRecoveryService {

    private static final Logger log = LoggerFactory.getLogger(PaymentRecoveryService.class);
    private static final ZoneId ZONE = ZoneId.of("America/Montevideo");
    private static final int FIRST_HOUR = 9;
    private static final int LAST_HOUR = 20;
    private static final int BATCH_SIZE = 300;
    static final int MAX_REMINDERS = 3;

    private final PaymentOperationRepository paymentOperationRepository;
    private final UserRepository userRepository;
    private final TeacherProfileRepository teacherProfileRepository;
    private final PaymentNotificationService paymentNotificationService;
    private final PaymentEventService paymentEventService;
    private final TransactionTemplate transactionTemplate;

    public PaymentRecoveryService(
        PaymentOperationRepository paymentOperationRepository,
        UserRepository userRepository,
        TeacherProfileRepository teacherProfileRepository,
        PaymentNotificationService paymentNotificationService,
        PaymentEventService paymentEventService,
        PlatformTransactionManager transactionManager
    ) {
        this.paymentOperationRepository = paymentOperationRepository;
        this.userRepository = userRepository;
        this.teacherProfileRepository = teacherProfileRepository;
        this.paymentNotificationService = paymentNotificationService;
        this.paymentEventService = paymentEventService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @Scheduled(cron = "${app.payments.dunning.cron:0 */30 * * * *}")
    public void runDunningCycle() {
        sendReminders(OffsetDateTime.now());
    }

    /** Manda los recordatorios que cada profesional activo. Por defecto nadie los tiene activos. */
    public void sendReminders(OffsetDateTime now) {
        int hour = now.atZoneSameInstant(ZONE).getHour();
        if (hour < FIRST_HOUR || hour >= LAST_HOUR) {
            return;
        }
        List<Long> ids = paymentOperationRepository.findIdsDueForReminder(
            now, now.minusDays(1), now.minusDays(3), now.minusDays(7), MAX_REMINDERS, PageRequest.of(0, BATCH_SIZE)
        );
        int sent = 0;
        for (Long id : ids) {
            try {
                // Una transaccion por cobro: si uno falla, los mails ya enviados quedan registrados y no se repiten.
                if (Boolean.TRUE.equals(transactionTemplate.execute(status -> sendReminder(id, now)))) {
                    sent++;
                }
            } catch (RuntimeException exception) {
                log.warn("No se pudo procesar el recordatorio operationId={}: {}", id, exception.getMessage());
            }
        }
        if (sent > 0) {
            log.info("Recordatorios enviados={}", sent);
        }
    }

    private boolean sendReminder(Long operationId, OffsetDateTime now) {
        PaymentOperation operation = paymentOperationRepository.findByIdForUpdate(operationId).orElse(null);
        // Pudo pagarse o silenciarse desde que se eligio.
        if (operation == null || operation.getRemindersMutedBy() != null || operation.getReconciliationDetail() != null
            || (operation.getStatus() != OperationStatus.CREATED && operation.getStatus() != OperationStatus.FAILURE)) {
            return false;
        }
        String payerEmail = resolvePayerEmail(operation.getStudentUserId());
        boolean overdue = operation.getDueAt() != null && operation.getDueAt().isBefore(now);
        String subject = overdue ? "MiCuota | Tenés un pago vencido" : "MiCuota | Recordatorio para completar tu pago";
        if (!paymentNotificationService.sendDunningReminderEmail(
            payerEmail, resolveTeacherName(operation.getTeacherId()), operation, subject, reminderText(operation, overdue))) {
            return false;
        }
        operation.setReminderCount(operation.getReminderCount() + 1);
        operation.setLastReminderAt(now);
        paymentOperationRepository.save(operation);
        paymentEventService.recordReminderSent(operation);
        return true;
    }

    private static String reminderText(PaymentOperation operation, boolean overdue) {
        if (operation.getStatus() == OperationStatus.FAILURE) {
            return "El último intento de pago fue rechazado. Probá de nuevo o elegí otra forma de pago desde el link.";
        }
        return (overdue ? "Este pago está vencido." : "Este pago sigue pendiente.")
            + " Desde el link podés ver todas las formas de pago. Si ya pagaste, avisale para que lo marque.";
    }

    @Scheduled(cron = "${app.payments.reconciliation.cron:0 5 2 * * *}")
    @Transactional
    public void runDailyReconciliation() {
        OffsetDateTime now = OffsetDateTime.now();
        List<PaymentOperation> operations = paymentOperationRepository.findAll();
        int mismatches = 0;
        String sample = null;

        for (PaymentOperation operation : operations) {
            boolean mismatch = isMismatch(operation, now);
            if (mismatch) {
                mismatches++;
                operation.setReconciliationStatus("MISMATCH");
                if (sample == null) {
                    sample = "operationId=" + operation.getId() + " status=" + operation.getStatus();
                }
            } else if (operation.getStatus() == OperationStatus.SUCCESS) {
                operation.setReconciliationStatus("MATCHED");
            } else {
                operation.setReconciliationStatus("PENDING");
            }
            operation.setLastReconciledAt(now);
        }

        paymentOperationRepository.saveAll(operations);

        if (mismatches > 0) {
            paymentNotificationService.sendOpsReconciliationAlert(mismatches, sample == null ? "sin muestra" : sample);
            log.warn("Daily reconciliation mismatches={}", mismatches);
        } else {
            log.info("Daily reconciliation completed with no mismatches");
        }
    }

    private String resolvePayerEmail(Long studentUserId) {
        if (studentUserId == null) {
            return null;
        }
        return userRepository.findById(studentUserId)
            .map(user -> user.getEmail() == null ? null : user.getEmail().trim().toLowerCase(Locale.ROOT))
            .orElse(null);
    }

    private String resolveTeacherName(Long teacherId) {
        if (teacherId == null) {
            return "Tu profesional";
        }
        return teacherProfileRepository.findById(teacherId)
            .map(profile -> profile.getDisplayName() == null || profile.getDisplayName().isBlank() ? "Tu profesional" : profile.getDisplayName())
            .orElse("Tu profesional");
    }

    private boolean isMismatch(PaymentOperation operation, OffsetDateTime now) {
        if (operation.getReconciliationDetail() != null) {
            return true;
        }
        if (operation.getStatus() == OperationStatus.SUCCESS) {
            // Figura pagado por Mercado Pago pero ningun pago verificado lo respalda.
            if (operation.getPaidMethod() == PaidMethod.MERCADOPAGO && isBlank(operation.getMpPaymentId())) {
                return true;
            }
            return isBlank(operation.getProviderReference()) || isBlank(operation.getCheckoutUrl());
        }

        // Un cobro manual sin pagar no es un descalce: nadie lo confirma salvo el profesional.
        if ((operation.getStatus() == OperationStatus.CREATED || operation.getStatus() == OperationStatus.PENDING)
            && operation.getProvider() != PaymentProviderType.MANUAL
            && operation.getCreatedAt() != null
            && operation.getCreatedAt().isBefore(now.minus(48, ChronoUnit.HOURS))) {
            return true;
        }

        // Un pago rechazado tampoco es un descalce: no entro plata.
        return false;
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
