package com.micuota.mvp.web;

import com.micuota.mvp.domain.UserRole;
import com.micuota.mvp.service.AuthSessionService;
import com.micuota.mvp.service.BackofficeService;
import com.micuota.mvp.service.BackofficeUserView;
import com.micuota.mvp.service.CourseView;
import com.micuota.mvp.service.CreateBackofficeUserRequest;
import com.micuota.mvp.service.CreateBackofficePaymentRequest;
import com.micuota.mvp.service.CreateCourseRequest;
import com.micuota.mvp.service.CreateEnrollmentRequest;
import com.micuota.mvp.domain.PaymentOperation;
import com.micuota.mvp.service.LaunchpadService;
import com.micuota.mvp.service.LaunchpadView;
import com.micuota.mvp.service.PaymentSettingsView;
import com.micuota.mvp.service.PaymentHealthView;
import com.micuota.mvp.service.PaymentEventView;
import com.micuota.mvp.service.PaymentKpiFrameworkView;
import com.micuota.mvp.service.PaymentKpiService;
import com.micuota.mvp.service.UpdatePaymentSettingsRequest;
import com.micuota.mvp.service.EnrollmentView;
import com.micuota.mvp.service.MarkPaymentPaidRequest;
import com.micuota.mvp.service.PaymentService;
import com.micuota.mvp.domain.PaymentProviderType;
import com.micuota.mvp.service.RecurringChargeView;
import com.micuota.mvp.service.RecurringChargeService;
import com.micuota.mvp.service.ProfessorDashboardView;
import com.micuota.mvp.service.SaveStudentBankAccountRequest;
import com.micuota.mvp.service.StudentDashboardView;
import com.micuota.mvp.service.PlanService;
import com.micuota.mvp.service.PlanUsageView;
import com.micuota.mvp.service.ReminderSettingsService;
import com.micuota.mvp.service.ReminderSettingsView;
import com.micuota.mvp.service.UpdateReminderSettingsRequest;
import com.micuota.mvp.service.StudentBankAccountService;
import com.micuota.mvp.service.StudentBankAccountView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/backoffice")
@Tag(name = "Backoffice", description = "Servicios privados del backoffice por tenant y rol")
@SecurityRequirement(name = "AuthToken")
public class BackofficeController {

    private final AuthSessionService authSessionService;
    private final BackofficeService backofficeService;
    private final PaymentService paymentService;
    private final PaymentKpiService paymentKpiService;
    private final LaunchpadService launchpadService;
    private final StudentBankAccountService studentBankAccountService;
    private final RecurringChargeService recurringChargeService;
    private final PlanService planService;
    private final ReminderSettingsService reminderSettingsService;

    public BackofficeController(
        AuthSessionService authSessionService,
        BackofficeService backofficeService,
        PaymentService paymentService,
        PaymentKpiService paymentKpiService,
        LaunchpadService launchpadService,
        StudentBankAccountService studentBankAccountService,
        RecurringChargeService recurringChargeService,
        PlanService planService,
        ReminderSettingsService reminderSettingsService
    ) {
        this.authSessionService = authSessionService;
        this.backofficeService = backofficeService;
        this.paymentService = paymentService;
        this.paymentKpiService = paymentKpiService;
        this.launchpadService = launchpadService;
        this.studentBankAccountService = studentBankAccountService;
        this.recurringChargeService = recurringChargeService;
        this.planService = planService;
        this.reminderSettingsService = reminderSettingsService;
    }

    @PostMapping("/users")
    @Operation(summary = "Crear usuario", description = "Crea usuarios TEACHER o STUDENT dentro del tenant autenticado. Requiere TENANT_ADMIN.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Usuario creado"),
        @ApiResponse(responseCode = "400", description = "Token invalido o permisos insuficientes", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
        @ApiResponse(responseCode = "422", description = "Payload invalido", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public BackofficeUserView createUser(
        @RequestHeader("X-Auth-Token") String token,
        @Valid @RequestBody CreateBackofficeUserRequest request
    ) {
        AuthSessionService.SessionContext session = authSessionService.requireSession(token);
        if (session.role() == UserRole.TENANT_ADMIN) {
            return backofficeService.createUser(session.tenantId(), request);
        }
        if (session.role() == UserRole.TEACHER && request.role() == UserRole.STUDENT) {
            return backofficeService.createUser(session.tenantId(), request);
        }
        throw new IllegalArgumentException("Operacion permitida solo para TENANT_ADMIN o TEACHER creando STUDENT");
    }

    @GetMapping("/users")
    @Operation(summary = "Listar usuarios", description = "Lista usuarios del tenant autenticado, opcionalmente filtrando por rol.")
    public List<BackofficeUserView> listUsers(
        @RequestHeader("X-Auth-Token") String token,
        @RequestParam(required = false) UserRole role
    ) {
        AuthSessionService.SessionContext session = authSessionService.requireSession(token);
        requireTenantAdminOrTeacher(session);
        return backofficeService.listUsers(session.tenantId(), role);
    }

    @PostMapping("/courses")
    @Operation(summary = "Crear curso", description = "Crea un curso asociado a un profesor del tenant autenticado.")
    public CourseView createCourse(
        @RequestHeader("X-Auth-Token") String token,
        @Valid @RequestBody CreateCourseRequest request
    ) {
        AuthSessionService.SessionContext session = authSessionService.requireSession(token);
        requireTenantAdminOrTeacher(session);
        return backofficeService.createCourse(session.tenantId(), request);
    }

    @GetMapping("/courses")
    @Operation(summary = "Listar cursos", description = "Lista cursos del tenant autenticado.")
    public List<CourseView> listCourses(@RequestHeader("X-Auth-Token") String token) {
        AuthSessionService.SessionContext session = authSessionService.requireSession(token);
        requireTenantAdminOrTeacher(session);
        return backofficeService.listCourses(session.tenantId());
    }

    @PostMapping("/payments/one-time")
    @Operation(summary = "Crear pago unico", description = "Crea una operacion ONE_TIME para el profesional autenticado.")
    public PaymentOperation createOneTimeFromBackoffice(
        @RequestHeader("X-Auth-Token") String token,
        @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
        @Valid @RequestBody CreateBackofficePaymentRequest request
    ) {
        AuthSessionService.SessionContext session = authSessionService.requireSession(token);
        requireTenantAdminOrTeacher(session);
        return paymentService.createOneTimeForBackoffice(session.tenantId(), session.userId(), session.role(), request, idempotencyKey);
    }

    @PostMapping("/payments/subscriptions")
    @Operation(summary = "Crear suscripcion", description = "Crea una operacion SUBSCRIPTION para el profesional autenticado.")
    public PaymentOperation createSubscriptionFromBackoffice(
        @RequestHeader("X-Auth-Token") String token,
        @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
        @Valid @RequestBody CreateBackofficePaymentRequest request
    ) {
        AuthSessionService.SessionContext session = authSessionService.requireSession(token);
        requireTenantAdminOrTeacher(session);
        // Sin Mercado Pago no hay suscripcion del procesador: MiCuota genera el cobro de cada mes.
        if (request.provider() == PaymentProviderType.MANUAL) {
            return recurringChargeService.createFromBackoffice(session.tenantId(), session.userId(), session.role(), request, idempotencyKey);
        }
        return paymentService.createSubscriptionForBackoffice(session.tenantId(), session.userId(), session.role(), request, idempotencyKey);
    }

    @GetMapping("/recurring-charges")
    @Operation(summary = "Cobros mensuales sin Mercado Pago", description = "Lista los cobros que MiCuota genera cada mes para transferencia, giro o efectivo.")
    public List<RecurringChargeView> listRecurringCharges(@RequestHeader("X-Auth-Token") String token) {
        AuthSessionService.SessionContext session = authSessionService.requireSession(token);
        requireTenantAdminOrTeacher(session);
        return recurringChargeService.listForBackoffice(session.tenantId(), session.userId(), session.role());
    }

    @PostMapping("/recurring-charges/{recurringChargeId}/stop")
    @Operation(summary = "Dejar de cobrar todos los meses", description = "No genera mas cobros mensuales; los ya creados quedan como estan.")
    public RecurringChargeView stopRecurringCharge(
        @RequestHeader("X-Auth-Token") String token,
        @PathVariable Long recurringChargeId
    ) {
        AuthSessionService.SessionContext session = authSessionService.requireSession(token);
        requireTenantAdminOrTeacher(session);
        return recurringChargeService.stopFromBackoffice(session.tenantId(), session.userId(), session.role(), recurringChargeId);
    }

    @GetMapping("/payments")
    @Operation(summary = "Listar pagos del profesional", description = "Devuelve operaciones recientes del profesional autenticado.")
    public List<PaymentOperation> listBackofficePayments(
        @RequestHeader("X-Auth-Token") String token,
        @RequestParam(required = false) Long teacherUserId
    ) {
        AuthSessionService.SessionContext session = authSessionService.requireSession(token);
        requireTenantAdminOrTeacher(session);
        return paymentService.lastOperationsForBackoffice(session.tenantId(), session.userId(), session.role(), teacherUserId);
    }

    @PostMapping("/payments/{operationId}/mark-paid")
    @Operation(summary = "Marcar como pagado", description = "Registra un pago recibido por transferencia, giro, efectivo u otro medio fuera de Mercado Pago.")
    public PaymentOperation markPaid(
        @RequestHeader("X-Auth-Token") String token,
        @PathVariable Long operationId,
        @Valid @RequestBody MarkPaymentPaidRequest request
    ) {
        AuthSessionService.SessionContext session = authSessionService.requireSession(token);
        requireTenantAdminOrTeacher(session);
        return paymentService.markPaidFromBackoffice(session.tenantId(), session.userId(), session.role(), operationId, request);
    }

    @PostMapping("/payments/{operationId}/shared")
    @Operation(summary = "Registrar envio", description = "Anota que el profesional compartio el link por WhatsApp, copia o QR.")
    public void markShared(@RequestHeader("X-Auth-Token") String token, @PathVariable Long operationId) {
        AuthSessionService.SessionContext session = authSessionService.requireSession(token);
        requireTenantAdminOrTeacher(session);
        paymentService.markSharedFromBackoffice(session.tenantId(), session.userId(), session.role(), operationId);
    }

    @PostMapping("/payments/{operationId}/mark-unpaid")
    @Operation(summary = "Deshacer pago marcado", description = "Vuelve a dejar sin pagar un cobro marcado a mano por error.")
    public PaymentOperation markUnpaid(
        @RequestHeader("X-Auth-Token") String token,
        @PathVariable Long operationId
    ) {
        AuthSessionService.SessionContext session = authSessionService.requireSession(token);
        requireTenantAdminOrTeacher(session);
        return paymentService.markUnpaidFromBackoffice(session.tenantId(), session.userId(), session.role(), operationId);
    }

    @GetMapping("/payments/by-course")
    @Operation(summary = "Listar pagos por curso", description = "Devuelve operaciones recientes filtradas por curso.")
    public List<PaymentOperation> listBackofficePaymentsByCourse(
        @RequestHeader("X-Auth-Token") String token,
        @RequestParam Long courseId,
        @RequestParam(required = false) Long teacherUserId
    ) {
        AuthSessionService.SessionContext session = authSessionService.requireSession(token);
        requireTenantAdminOrTeacher(session);
        return paymentService.lastOperationsForBackofficeAndCourse(
            session.tenantId(),
            session.userId(),
            session.role(),
            teacherUserId,
            courseId
        );
    }

    @GetMapping("/payments/{operationId}/events")
    @Operation(summary = "Timeline de cobro", description = "Devuelve eventos auditables de una operacion de pago del profesional autenticado.")
    public List<PaymentEventView> paymentTimeline(
        @RequestHeader("X-Auth-Token") String token,
        @PathVariable Long operationId,
        @RequestParam(required = false) Long teacherUserId
    ) {
        AuthSessionService.SessionContext session = authSessionService.requireSession(token);
        requireTenantAdminOrTeacher(session);
        return paymentService.timelineForBackoffice(
            session.tenantId(),
            session.userId(),
            session.role(),
            teacherUserId,
            operationId
        );
    }

    @GetMapping("/payments/health")
    @Operation(summary = "Salud de cobranzas", description = "Resumen de conversion, mora, recupero y reconciliacion para el profesional autenticado.")
    public PaymentHealthView paymentHealth(
        @RequestHeader("X-Auth-Token") String token,
        @RequestParam(required = false) Long teacherUserId
    ) {
        AuthSessionService.SessionContext session = authSessionService.requireSession(token);
        requireTenantAdminOrTeacher(session);
        return paymentService.paymentHealthForBackoffice(session.tenantId(), session.userId(), session.role(), teacherUserId);
    }

    @GetMapping("/payments/kpi-framework")
    @Operation(summary = "KPI framework de pagos", description = "Devuelve activacion, conversion, retencion, revenue y riesgo para el tenant autenticado.")
    public PaymentKpiFrameworkView paymentKpiFramework(@RequestHeader("X-Auth-Token") String token) {
        AuthSessionService.SessionContext session = authSessionService.requireSession(token);
        requireTenantAdmin(session);
        return paymentKpiService.buildTenantKpis(session.tenantId());
    }

    @PostMapping("/enrollments")
    @Operation(summary = "Inscribir alumno", description = "Asocia un alumno/paciente a un curso dentro del tenant autenticado.")
    public EnrollmentView createEnrollment(
        @RequestHeader("X-Auth-Token") String token,
        @Valid @RequestBody CreateEnrollmentRequest request
    ) {
        AuthSessionService.SessionContext session = authSessionService.requireSession(token);
        requireTenantAdminOrTeacher(session);
        return backofficeService.enrollStudent(session.tenantId(), request);
    }

    @GetMapping("/enrollments")
    @Operation(summary = "Listar inscripciones", description = "Devuelve las inscripciones curso-alumno del tenant autenticado.")
    public List<EnrollmentView> listEnrollments(@RequestHeader("X-Auth-Token") String token) {
        AuthSessionService.SessionContext session = authSessionService.requireSession(token);
        requireTenantAdminOrTeacher(session);
        return backofficeService.listEnrollments(session.tenantId());
    }

    @GetMapping("/launchpad")
    @Operation(summary = "Launchpad freemium", description = "Resume activacion, checklist y siguientes pasos para los primeros usuarios del tenant.")
    public LaunchpadView launchpad(@RequestHeader("X-Auth-Token") String token) {
        AuthSessionService.SessionContext session = authSessionService.requireSession(token);
        requireTenantAdminOrTeacher(session);
        return launchpadService.buildTenantLaunchpad(session.tenantId());
    }

    @GetMapping("/plan")
    @Operation(summary = "Uso del plan", description = "Cobros pagados en el mes, limite gratis y precio fijo mensual.")
    public PlanUsageView plan(@RequestHeader("X-Auth-Token") String token) {
        AuthSessionService.SessionContext session = authSessionService.requireSession(token);
        requireTenantAdminOrTeacher(session);
        return planService.usage(session.tenantId());
    }

    @GetMapping("/payment-settings")
    @Operation(summary = "Ver configuracion de cobro manual", description = "Devuelve alias y banco para transferencias manuales del usuario autenticado.")
    public PaymentSettingsView paymentSettings(@RequestHeader("X-Auth-Token") String token) {
        AuthSessionService.SessionContext session = authSessionService.requireSession(token);
        requireTeacher(session);
        return backofficeService.getPaymentSettings(session.tenantId(), session.userId());
    }

    @PostMapping("/payment-settings")
    @Operation(summary = "Actualizar configuracion de cobro manual", description = "Actualiza alias y banco para transferencias manuales del usuario autenticado.")
    public PaymentSettingsView updatePaymentSettings(
        @RequestHeader("X-Auth-Token") String token,
        @RequestBody UpdatePaymentSettingsRequest request
    ) {
        AuthSessionService.SessionContext session = authSessionService.requireSession(token);
        requireTeacher(session);
        return backofficeService.updatePaymentSettings(session.tenantId(), session.userId(), request);
    }

    @GetMapping("/reminder-settings")
    @Operation(summary = "Ver recordatorios por mail", description = "Si estan activos, cada cuanto y en que casos se avisa a los clientes.")
    public ReminderSettingsView reminderSettings(@RequestHeader("X-Auth-Token") String token) {
        AuthSessionService.SessionContext session = authSessionService.requireSession(token);
        requireTeacher(session);
        return reminderSettingsService.get(session.userId());
    }

    @PostMapping("/reminder-settings")
    @Operation(summary = "Cambiar recordatorios por mail", description = "Los casos que se activan rigen desde ahora: no se avisa por cobros anteriores.")
    public ReminderSettingsView updateReminderSettings(
        @RequestHeader("X-Auth-Token") String token,
        @Valid @RequestBody UpdateReminderSettingsRequest request
    ) {
        AuthSessionService.SessionContext session = authSessionService.requireSession(token);
        requireTeacher(session);
        return reminderSettingsService.update(session.userId(), request);
    }

    @PostMapping("/payments/{operationId}/reminders/mute")
    @Operation(summary = "Olvidar recordatorio", description = "No se mandan mas recordatorios por mail de este cobro.")
    public PaymentOperation muteReminders(@RequestHeader("X-Auth-Token") String token, @PathVariable Long operationId) {
        AuthSessionService.SessionContext session = authSessionService.requireSession(token);
        requireTenantAdminOrTeacher(session);
        return reminderSettingsService.muteFromBackoffice(session.tenantId(), session.userId(), session.role(), operationId);
    }

    @PostMapping("/payments/{operationId}/reminders/unmute")
    @Operation(summary = "Reactivar recordatorio", description = "Deshace 'olvidar recordatorio', salvo que lo haya pedido el cliente.")
    public PaymentOperation unmuteReminders(@RequestHeader("X-Auth-Token") String token, @PathVariable Long operationId) {
        AuthSessionService.SessionContext session = authSessionService.requireSession(token);
        requireTenantAdminOrTeacher(session);
        return reminderSettingsService.unmuteFromBackoffice(session.tenantId(), session.userId(), session.role(), operationId);
    }

    @GetMapping("/student-bank-accounts")
    @Operation(summary = "Listar cuentas bancarias de alumnos", description = "Devuelve cuentas asociadas a alumnos del tenant, opcionalmente filtradas por alumno.")
    public List<StudentBankAccountView> listStudentBankAccounts(
        @RequestHeader("X-Auth-Token") String token,
        @RequestParam(required = false) Long studentUserId
    ) {
        AuthSessionService.SessionContext session = authSessionService.requireSession(token);
        requireTenantAdminOrTeacher(session);
        return studentBankAccountService.listAccounts(session.tenantId(), studentUserId);
    }

    @PostMapping("/student-bank-accounts")
    @Operation(summary = "Validar y asociar cuenta bancaria de alumno", description = "Valida la cuenta con Prometeo y la asocia al alumno para simplificar cobros posteriores.")
    public StudentBankAccountView validateAndSaveStudentBankAccount(
        @RequestHeader("X-Auth-Token") String token,
        @Valid @RequestBody SaveStudentBankAccountRequest request
    ) {
        AuthSessionService.SessionContext session = authSessionService.requireSession(token);
        requireTenantAdminOrTeacher(session);
        return studentBankAccountService.validateAndSave(session.tenantId(), session.userId(), request);
    }

    @GetMapping("/dashboard/professor")
    @Operation(summary = "Dashboard profesor", description = "Resumen de cursos y pagos recientes para TENANT_ADMIN o TEACHER.")
    public ProfessorDashboardView professorDashboard(@RequestHeader("X-Auth-Token") String token) {
        AuthSessionService.SessionContext session = authSessionService.requireSession(token);
        requireTenantAdminOrTeacher(session);
        return backofficeService.getProfessorDashboard(session.tenantId(), session.userId());
    }

    @GetMapping("/dashboard/student")
    @Operation(summary = "Dashboard alumno", description = "Resumen de cursos y pagos del alumno autenticado (solo STUDENT).")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Dashboard generado"),
        @ApiResponse(responseCode = "400", description = "Operacion permitida solo para STUDENT o token invalido", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public StudentDashboardView studentDashboard(@RequestHeader("X-Auth-Token") String token) {
        AuthSessionService.SessionContext session = authSessionService.requireSession(token);
        if (session.role() != UserRole.STUDENT) {
            throw new IllegalArgumentException("Operacion permitida solo para STUDENT");
        }
        return backofficeService.getStudentDashboard(session.tenantId(), session.userId());
    }

    private void requireTenantAdmin(AuthSessionService.SessionContext session) {
        if (session.role() != UserRole.TENANT_ADMIN) {
            throw new IllegalArgumentException("Operacion permitida solo para TENANT_ADMIN");
        }
    }

    private void requireTenantAdminOrTeacher(AuthSessionService.SessionContext session) {
        if (session.role() != UserRole.TENANT_ADMIN && session.role() != UserRole.TEACHER) {
            throw new IllegalArgumentException("Operacion permitida para TENANT_ADMIN o TEACHER");
        }
    }

    private void requireTeacher(AuthSessionService.SessionContext session) {
        if (session.role() != UserRole.TEACHER) {
            throw new IllegalArgumentException("Operacion permitida solo para TEACHER");
        }
    }
}
