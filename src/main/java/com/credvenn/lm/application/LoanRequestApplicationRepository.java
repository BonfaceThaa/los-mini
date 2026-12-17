package com.credvenn.lm.application;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LoanRequestApplicationRepository extends JpaRepository<LoanRequestApplication, String> {

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_READ)
    @org.springframework.data.jpa.repository.Query("""
            select a from LoanRequestApplication a where a.tenantId = :tenantId
            and (a.selectedLoanProductMappingId = :mappingId or trim(a.selectedFineractProductId) = :remoteId
                 or trim(a.approvedFineractProductId) = :remoteId)
            """)
    List<LoanRequestApplication> findProductReferencesForUpdate(@org.springframework.data.repository.query.Param("tenantId") String tenantId,
            @org.springframework.data.repository.query.Param("mappingId") String mappingId,
            @org.springframework.data.repository.query.Param("remoteId") String remoteId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    Optional<LoanRequestApplication> findForLogbookUpdateByTenantIdAndId(String tenantId, String id);

    List<LoanRequestApplication> findAllByTenantIdOrderByCreatedAtDesc(String tenantId);

    Page<LoanRequestApplication> findAllByTenantId(String tenantId, Pageable pageable);

    Page<LoanRequestApplication> findAllByTenantIdAndStatus(String tenantId, ApplicationStatus status, Pageable pageable);

    @Query("select a from LoanRequestApplication a where a.tenantId = :tenantId and a.phoneNumber = :phone")
    Page<LoanRequestApplication> searchByPhone(@Param("tenantId") String tenantId, @Param("phone") String phone, Pageable pageable);

    @Query("select a from LoanRequestApplication a where a.tenantId = :tenantId and a.nationalId = :nationalId")
    Page<LoanRequestApplication> searchByNationalId(@Param("tenantId") String tenantId, @Param("nationalId") String nationalId, Pageable pageable);

    @Query("""
            select a from LoanRequestApplication a where a.tenantId = :tenantId and (
                lower(a.applicantFirstName) like :prefix escape '!'
                or lower(a.applicantMiddleName) like :prefix escape '!'
                or lower(a.applicantLastName) like :prefix escape '!')
            """)
    Page<LoanRequestApplication> searchByName(@Param("tenantId") String tenantId, @Param("prefix") String prefix, Pageable pageable);

    Optional<LoanRequestApplication> findByIdAndTenantId(String id, String tenantId);

    Optional<LoanRequestApplication> findByTenantIdAndFineractLoanId(String tenantId, String fineractLoanId);

    List<LoanRequestApplication> findAllByTenantIdAndStatusInAndCreatedAtAfterOrderByCreatedAtDesc(
            String tenantId,
            Collection<ApplicationStatus> statuses,
            Instant createdAt);

    List<LoanRequestApplication> findAllByTenantIdAndStatusAndFineractLoanIdIsNotNullOrderByCreatedAtDesc(
            String tenantId,
            ApplicationStatus status);

    List<LoanRequestApplication> findAllByTenantIdAndFineractLoanIdIsNotNullAndInstallmentAmountIsNotNullOrderByCreatedAtAsc(
            String tenantId);

    List<LoanRequestApplication> findAllByTenantIdAndStatusAndAssignedDeviceIdIsNotNullAndAssignedDeviceImei1IsNotNullAndFineractLoanIdIsNotNullOrderByCreatedAtAsc(
            String tenantId,
            ApplicationStatus status);

    boolean existsByTenantIdAndOriginationProfileId(String tenantId, String originationProfileId);

    long countByTenantIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(String tenantId, Instant start, Instant end);
}
