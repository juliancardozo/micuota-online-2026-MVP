package com.micuota.mvp.repository;

import com.micuota.mvp.domain.PaymentOperation;
import com.micuota.mvp.domain.OperationStatus;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentOperationRepository extends JpaRepository<PaymentOperation, Long> {
    List<PaymentOperation> findTop20ByTeacherIdOrderByCreatedAtDesc(Long teacherId);
    List<PaymentOperation> findByTeacherIdOrderByCreatedAtDesc(Long teacherId);
    List<PaymentOperation> findByTeacherIdInOrderByCreatedAtDesc(List<Long> teacherIds);
    List<PaymentOperation> findTop50ByTeacherIdAndCourseIdOrderByCreatedAtDesc(Long teacherId, Long courseId);
    List<PaymentOperation> findTop50ByTeacherIdInAndCourseIdOrderByCreatedAtDesc(List<Long> teacherIds, Long courseId);
    List<PaymentOperation> findTop50ByStudentUserIdOrderByCreatedAtDesc(Long studentUserId);
    List<PaymentOperation> findTop300ByStatusInAndNextRetryAtLessThanEqualOrderByNextRetryAtAsc(List<OperationStatus> statuses, OffsetDateTime nextRetryAt);
    List<PaymentOperation> findTop300ByStatusInAndCreatedAtBeforeOrderByCreatedAtAsc(List<OperationStatus> statuses, OffsetDateTime createdAt);
    List<PaymentOperation> findTop300ByStatusNotAndDueAtBeforeOrderByDueAtAsc(OperationStatus status, OffsetDateTime dueAt);
    Optional<PaymentOperation> findByProviderReference(String providerReference);
    Optional<PaymentOperation> findByExternalReference(String externalReference);
    Optional<PaymentOperation> findByPublicToken(String publicToken);
    long countByReconciliationStatus(String reconciliationStatus);
    Optional<PaymentOperation> findByTeacherIdAndIdempotencyKey(Long teacherId, String idempotencyKey);

    // [tenantId, suma de marketplace_fee, cantidad de cobros] de los cobros con comision en el estado dado.
    @Query("""
        select tp.user.tenant.id, coalesce(sum(op.marketplaceFeeAmount), 0), count(op)
        from PaymentOperation op, TeacherProfile tp
        where op.teacherId = tp.id and op.status = :status and op.marketplaceFeeAmount is not null
            and (op.paidMethod is null or op.paidMethod = com.micuota.mvp.domain.PaidMethod.MERCADOPAGO)
        group by tp.user.tenant.id
        """)
    List<Object[]> sumMarketplaceFeesByTenant(@Param("status") OperationStatus status);

    // [tenantId, cantidad] de cobros pagados desde una fecha, con cualquier medio de pago.
    @Query("""
        select tp.user.tenant.id, count(op)
        from PaymentOperation op, TeacherProfile tp
        where op.teacherId = tp.id and op.status = :status and op.paidAt >= :from
        group by tp.user.tenant.id
        """)
    List<Object[]> countPaidByTenantSince(@Param("status") OperationStatus status, @Param("from") OffsetDateTime from);

    // SQL directo y fuera de la entidad: guardar el cobro desde otro proceso no puede pisar este dato.
    @Modifying
    @Query(value = "update payment_operations set shared_at = now() where id = :id and shared_at is null", nativeQuery = true)
    int markShared(@Param("id") Long id);

    // Bloqueo de fila (SELECT ... FOR UPDATE) para serializar webhooks concurrentes sobre la misma operacion.
    // Debe ser la primera lectura de la fila dentro de la transaccion para que el estado leido sea el ya commiteado.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PaymentOperation p where p.id = :id")
    Optional<PaymentOperation> findByIdForUpdate(@Param("id") Long id);
}
