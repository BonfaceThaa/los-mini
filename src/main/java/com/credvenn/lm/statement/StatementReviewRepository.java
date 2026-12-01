package com.credvenn.lm.statement;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StatementReviewRepository extends JpaRepository<StatementReview, String> {

    Optional<StatementReview> findFirstByApplicationIdOrderByCreatedAtDesc(String applicationId);

    Optional<StatementReview> findFirstByTenantIdAndApplicationIdOrderByCreatedAtDesc(String tenantId, String applicationId);

    Optional<StatementReview> findFirstByStatementAnalysisIdOrderByCreatedAtDesc(String statementAnalysisId);

    Optional<StatementReview> findFirstByTenantIdAndStatementAnalysisIdOrderByCreatedAtDesc(String tenantId, String statementAnalysisId);

    boolean existsByTenantIdAndStatementAnalysisIdAndDecisionSource(String tenantId, String statementAnalysisId, StatementReviewSource source);
}
