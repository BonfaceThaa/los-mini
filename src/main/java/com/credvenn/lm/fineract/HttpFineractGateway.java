package com.credvenn.lm.fineract;

import com.credvenn.lm.application.LoanRequestApplication;
import com.credvenn.lm.common.exception.BadRequestException;
import com.credvenn.lm.common.exception.NotFoundException;
import com.credvenn.lm.common.logging.LoggingContext;
import com.credvenn.lm.tenant.Tenant;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class HttpFineractGateway implements FineractGateway {

    private static final Logger log = LoggerFactory.getLogger(HttpFineractGateway.class);
    private static final String OVERDUE_LOANS_REPORT_NAME = "Loan payments due (Overdue Loans)";

    private final RestClient restClient;
    private final FineractProperties properties;

    public HttpFineractGateway(@Qualifier("fineractRestClient") RestClient fineractRestClient, FineractProperties properties) {
        this.restClient = fineractRestClient;
        this.properties = properties;
    }

    @Override
    public void updateClientPhone(Tenant tenant, String fineractClientId, String phone) {
        put("/clients/" + fineractClientId, tenant, Map.of("mobileNo", phone));
    }

    @Override
    public String createClient(Tenant tenant, LoanRequestApplication application) {
        try (LoggingContext.Scope ignored = LoggingContext.withTenantAndApplication(tenant.getId(), application.getId())) {
            log.info("Creating Fineract client for tenantFineractId={}", tenant.getFineractTenantId());
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("officeId", properties.defaultOfficeId());
            payload.put("legalFormId", properties.resolvedLegalFormId());
            payload.put("firstname", application.getApplicantFirstName());
            payload.put("lastname", application.getApplicantLastName());
            payload.put("mobileNo", application.getPhoneNumber());
            payload.put("externalId", application.getId());
            payload.put("active", true);
            payload.put("activationDate", today());
            payload.put("submittedOnDate", today());
            payload.put("dateFormat", properties.dateFormat());
            payload.put("locale", properties.locale());
            Map<?, ?> response = post("/clients", tenant, payload);
            String resourceId = extractResourceId(response);
            log.info("Created Fineract client resourceId={}", resourceId);
            return resourceId;
        }
    }

    @Override
    public List<FineractLoanProduct> fetchActiveLoanProducts(Tenant tenant) {
        log.debug("Fetching active Fineract loan products for tenantFineractId={}", tenant.getFineractTenantId());
        Object response = restClient.get()
                .uri("/loanproducts")
                .headers(headers -> applyHeaders(headers, tenant))
                .retrieve()
                .body(Object.class);
        List<Map<String, Object>> items = new ArrayList<>();
        if (response instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> map) {
                    items.add((Map<String, Object>) map);
                }
            }
        } else if (response instanceof Map<?, ?> map && map.get("pageItems") instanceof List<?> pageItems) {
            for (Object item : pageItems) {
                if (item instanceof Map<?, ?> child) {
                    items.add((Map<String, Object>) child);
                }
            }
        }
        List<FineractLoanProduct> products = items.stream()
                .filter(item -> Boolean.TRUE.equals(item.getOrDefault("active", Boolean.TRUE)))
                .map(this::toLoanProduct)
                .toList();
        log.info("Fetched {} active Fineract loan products for tenantFineractId={}", products.size(), tenant.getFineractTenantId());
        return products;
    }

    @Override
    public List<FineractClient> fetchClients(Tenant tenant) {
        log.info("Fetching Fineract clients for tenantFineractId={}", tenant.getFineractTenantId());
        Object response = restClient.get()
                .uri("/clients")
                .headers(headers -> applyHeaders(headers, tenant))
                .retrieve()
                .body(Object.class);
        List<Map<String, Object>> items = new ArrayList<>();
        if (response instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> map) {
                    items.add((Map<String, Object>) map);
                }
            }
        } else if (response instanceof Map<?, ?> map) {
            Object pageItems = map.get("pageItems");
            if (pageItems instanceof List<?> list) {
                for (Object item : list) {
                    if (item instanceof Map<?, ?> child) {
                        items.add((Map<String, Object>) child);
                    }
                }
            }
        }
        List<FineractClient> clients = items.stream().map(this::toClient).toList();
        log.info("Fetched {} Fineract clients for tenantFineractId={}", clients.size(), tenant.getFineractTenantId());
        return clients;
    }

    @Override
    public FineractClient fetchClient(Tenant tenant, String fineractClientId) {
        log.info("Fetching Fineract client fineractClientId={} tenantFineractId={}", fineractClientId, tenant.getFineractTenantId());
        Object response = restClient.get()
                .uri("/clients/{clientId}", fineractClientId)
                .headers(headers -> applyHeaders(headers, tenant))
                .retrieve()
                .body(Object.class);
        if (response instanceof Map<?, ?> map) {
            return toClient((Map<String, Object>) map);
        }
        throw new NotFoundException("Fineract client not found");
    }

    @Override
    public String createLoanProduct(Tenant tenant, CreateLoanProductRequest request) {
        log.info("Creating Fineract loan product name={} currencyCode={} numberOfRepayments={}", request.name(), request.currencyCode(), request.numberOfRepayments());
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("name", request.name());
        payload.put("shortName", request.shortName());
        payload.put("description", request.description());
        payload.put("currencyCode", request.currencyCode());
        payload.put("digitsAfterDecimal", 2);
        payload.put("inMultiplesOf", 1);
        payload.put("principal", request.principal());
        payload.put("minPrincipal", request.minPrincipal());
        payload.put("maxPrincipal", request.maxPrincipal());
        payload.put("numberOfRepayments", request.numberOfRepayments());
        payload.put("minNumberOfRepayments", request.numberOfRepayments());
        payload.put("maxNumberOfRepayments", request.numberOfRepayments());
        payload.put("repaymentEvery", request.repaymentEvery());
        payload.put("repaymentFrequencyType", request.repaymentFrequencyType());
        payload.put("interestRatePerPeriod", request.interestRatePerPeriod());
        payload.put("interestRateFrequencyType", request.interestRateFrequencyType());
        payload.put("amortizationType", request.amortizationType());
        payload.put("interestType", request.interestType());
        payload.put("interestCalculationPeriodType", request.interestCalculationPeriodType());
        payload.put("transactionProcessingStrategyCode",
                request.transactionProcessingStrategyCode() == null || request.transactionProcessingStrategyCode().isBlank()
                        ? properties.transactionProcessingStrategyCode()
                        : request.transactionProcessingStrategyCode());
        payload.put("accountingRule", 2);
        payload.put("loanPortfolioAccountId", request.loanPortfolioAccountId());
        payload.put("fundSourceAccountId", request.fundSourceAccountId());
        payload.put("interestOnLoanAccountId", request.interestOnLoanAccountId());
        payload.put("incomeFromFeeAccountId", request.incomeFromFeeAccountId());
        payload.put("incomeFromPenaltyAccountId", request.incomeFromPenaltyAccountId());
        payload.put("incomeFromRecoveryAccountId", request.incomeFromRecoveryAccountId());
        payload.put("writeOffAccountId", request.writeOffAccountId());
        payload.put("transfersInSuspenseAccountId", request.transfersInSuspenseAccountId());
        payload.put("overpaymentLiabilityAccountId", request.overpaymentLiabilityAccountId());
        payload.put("dateFormat", properties.dateFormat());
        payload.put("locale", properties.locale());
        payload.put("isInterestRecalculationEnabled", false);
        payload.put("daysInMonthType", 1);
        payload.put("daysInYearType", 1);
        Map<?, ?> response = post("/loanproducts", tenant, payload);
        String resourceId = extractResourceId(response);
        log.info("Created Fineract loan product resourceId={}", resourceId);
        return resourceId;
    }

    @Override
    public void updateLoanProduct(Tenant tenant, String fineractProductId, UpdateLoanProductRequest request) {
        log.info("Updating Fineract loan product fineractProductId={} name={} currencyCode={} numberOfRepayments={}",
                fineractProductId,
                request.name(),
                request.currencyCode(),
                request.numberOfRepayments());
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("name", request.name());
        payload.put("shortName", request.shortName());
        if (request.description() != null) {
            payload.put("description", request.description());
        }

        payload.put("currencyCode", request.currencyCode());
        payload.put("digitsAfterDecimal", 2);
        payload.put("inMultiplesOf", 1);
        payload.put("principal", request.principal());
        payload.put("minPrincipal", request.minPrincipal());
        payload.put("maxPrincipal", request.maxPrincipal());
        payload.put("numberOfRepayments", request.numberOfRepayments());
        payload.put("minNumberOfRepayments", request.numberOfRepayments());
        payload.put("maxNumberOfRepayments", request.numberOfRepayments());
        payload.put("repaymentEvery", request.repaymentEvery());
        payload.put("repaymentFrequencyType", request.repaymentFrequencyType());
        payload.put("interestRatePerPeriod", request.interestRatePerPeriod());
        payload.put("interestRateFrequencyType", request.interestRateFrequencyType());
        payload.put("amortizationType", request.amortizationType());
        payload.put("interestType", request.interestType());
        payload.put("interestCalculationPeriodType", request.interestCalculationPeriodType());
        payload.put("transactionProcessingStrategyCode",
                request.transactionProcessingStrategyCode() == null || request.transactionProcessingStrategyCode().isBlank()
                        ? properties.transactionProcessingStrategyCode()
                        : request.transactionProcessingStrategyCode());
        payload.put("dateFormat", properties.dateFormat());
        payload.put("locale", properties.locale());
        payload.put("isInterestRecalculationEnabled", false);
        payload.put("daysInMonthType", 1);
        payload.put("daysInYearType", 1);
        if (request.loanPortfolioAccountId() != null) {
            payload.put("accountingRule", 2);
            payload.put("loanPortfolioAccountId", request.loanPortfolioAccountId());
            payload.put("fundSourceAccountId", request.fundSourceAccountId());
            payload.put("interestOnLoanAccountId", request.interestOnLoanAccountId());
            payload.put("incomeFromFeeAccountId", request.incomeFromFeeAccountId());
            payload.put("incomeFromPenaltyAccountId", request.incomeFromPenaltyAccountId());
            payload.put("incomeFromRecoveryAccountId", request.incomeFromRecoveryAccountId());
            payload.put("writeOffAccountId", request.writeOffAccountId());
            payload.put("transfersInSuspenseAccountId", request.transfersInSuspenseAccountId());
            payload.put("overpaymentLiabilityAccountId", request.overpaymentLiabilityAccountId());
        }
        put("/loanproducts/%s".formatted(fineractProductId), tenant, payload);
        log.info("Updated Fineract loan product fineractProductId={}", fineractProductId);
    }

    @Override
    public CreatedGlAccount createGlAccount(Tenant tenant, CreateGlAccountRequest request) {
        log.info("Creating Fineract GL account name={} glCode={} type={} usage={}",
                request.name(),
                request.glCode(),
                request.type(),
                request.usage());
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("name", request.name());
        payload.put("glCode", request.glCode());
        payload.put("manualEntriesAllowed", request.manualEntriesAllowed());
        payload.put("type", request.type());
        payload.put("usage", request.usage());
        if (request.parentId() != null) {
            payload.put("parentId", request.parentId());
        }
        if (request.tagId() != null) {
            payload.put("tagId", request.tagId());
        }
        if (request.description() != null && !request.description().isBlank()) {
            payload.put("description", request.description());
        }
        Map<?, ?> response = post("/glaccounts", tenant, payload);
        String resourceId = extractResourceId(response);
        log.info("Created Fineract GL account resourceId={} glCode={}", resourceId, request.glCode());
        return new CreatedGlAccount(Long.parseLong(resourceId), request.glCode());
    }

    @Override
    public CreatedAccountingRule createAccountingRule(Tenant tenant, CreateAccountingRuleRequest request) {
        log.info("Creating Fineract accounting rule name={} officeId={} debitAccountId={} creditAccountId={}",
                request.name(),
                request.officeId(),
                request.accountToDebit(),
                request.accountToCredit());
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("name", request.name());
        payload.put("officeId", request.officeId());
        payload.put("accountToDebit", request.accountToDebit());
        payload.put("accountToCredit", request.accountToCredit());
        if (request.description() != null && !request.description().isBlank()) {
            payload.put("description", request.description());
        }
        Map<?, ?> response = post("/accountingrules", tenant, payload);
        String resourceId = extractResourceId(response);
        log.info("Created Fineract accounting rule resourceId={} name={}", resourceId, request.name());
        return new CreatedAccountingRule(Long.parseLong(resourceId), request.name());
    }

    @Override
    public String createPendingLoan(
            Tenant tenant,
            LoanRequestApplication application,
            FineractLoanProduct product,
            BigDecimal approvedAmount,
            Integer approvedTermMonths) {
        try (LoggingContext.Scope ignored = LoggingContext.withTenantAndApplication(tenant.getId(), application.getId())) {
            int repaymentEvery = product.repaymentEvery() == null ? 1 : product.repaymentEvery();
            int numberOfRepayments = product.numberOfRepayments() == null ? approvedTermMonths : product.numberOfRepayments();
            int loanTermFrequency = deriveLoanTermFrequency(approvedTermMonths, repaymentEvery, numberOfRepayments);
            log.info(
                    "Creating pending Fineract loan for fineractClientId={} fineractProductId={} approvedAmount={} approvedTermMonths={} loanTermFrequency={} repaymentEvery={} numberOfRepayments={}",
                    application.getFineractClientId(),
                    product.id(),
                    approvedAmount,
                    approvedTermMonths,
                    loanTermFrequency,
                    repaymentEvery,
                    numberOfRepayments);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("clientId", Long.parseLong(application.getFineractClientId()));
            payload.put("productId", Long.parseLong(product.id()));
            payload.put("loanType", product.loanType() == null ? "individual" : product.loanType());
            payload.put("interestType", product.interestType());
            payload.put("interestCalculationPeriodType", product.interestCalculationPeriodType());
            payload.put("interestRatePerPeriod", product.interestRatePerPeriod());
            payload.put("amortizationType", product.amortizationType());
            payload.put("principal", approvedAmount);
            payload.put("loanTermFrequency", loanTermFrequency);
            payload.put("loanTermFrequencyType", product.repaymentFrequencyType() == null ? 2 : product.repaymentFrequencyType());
            payload.put("numberOfRepayments", numberOfRepayments);
            payload.put("repaymentEvery", repaymentEvery);
            payload.put("repaymentFrequencyType", product.repaymentFrequencyType() == null ? 2 : product.repaymentFrequencyType());
            payload.put("submittedOnDate", today());
            payload.put("expectedDisbursementDate", today());
            payload.put("dateFormat", properties.dateFormat());
            payload.put("locale", properties.locale());
            payload.put("transactionProcessingStrategyCode", "mifos-standard-strategy");
            Map<?, ?> response = post("/loans", tenant, payload);
            String resourceId = extractResourceId(response);
            log.info("Created pending Fineract loan resourceId={}", resourceId);
            return resourceId;
        }
    }

    @Override
    public java.util.Optional<LoanSummary> findSecuredLoan(Tenant tenant, LoanRequestApplication application) {
        String externalId = "los-" + application.getId();
        Object response = restClient.get().uri(builder -> builder.path("/loans").queryParam("externalId", externalId).queryParam("limit", 2).build())
            .headers(headers -> applyHeaders(headers, tenant)).retrieve().body(Object.class);
        if (!(response instanceof Map<?,?> page) || !(page.get("pageItems") instanceof List<?>))
            throw new BadRequestException("Remote loan search response is incomplete; manual reconciliation required");
        List<Map<String,Object>> matches = extractItems(response, "pageItems");
        if (matches.isEmpty()) return java.util.Optional.empty();
        if (matches.size() != 1) throw new BadRequestException("Ambiguous remote loan reference; manual reconciliation required");
        var loan = matches.getFirst();
        if (!externalId.equals(text(loan.get("externalId")))
            || !application.getFineractClientId().equals(text(loan.get("clientId")))
            || !application.getApprovedFineractProductId().equals(text(loan.get("loanProductId")))
            || loan.get("principal") == null || application.getApprovedAmount().compareTo(new BigDecimal(loan.get("principal").toString())) != 0)
            throw new BadRequestException("Remote loan reference does not match approved application; manual reconciliation required");
        if (!(loan.get("status") instanceof Map<?,?> status) || loan.get("id") == null)
            throw new BadRequestException("Remote loan response is incomplete");
        return java.util.Optional.of(new LoanSummary(text(loan.get("id")),Boolean.TRUE.equals(status.get("active")),text(status.get("code"))));
    }

    @Override
    public String createSecuredPendingLoan(Tenant tenant, LoanRequestApplication application,
            FineractLoanProduct product, String transactionProcessingStrategyCode) {
        var existing = findSecuredLoan(tenant, application);
        if (existing.isPresent()) return existing.get().id();
        Map<String,Object> payload = new LinkedHashMap<>();
        payload.put("externalId", "los-" + application.getId());
        payload.put("clientId", Long.parseLong(application.getFineractClientId()));
        payload.put("productId", Long.parseLong(product.id()));
        payload.put("loanType", "individual");
        payload.put("principal", application.getApprovedAmount());
        payload.put("numberOfRepayments", product.numberOfRepayments());
        payload.put("repaymentEvery", product.repaymentEvery());
        payload.put("repaymentFrequencyType", product.repaymentFrequencyType());
        payload.put("loanTermFrequency", Math.multiplyExact(product.numberOfRepayments(), product.repaymentEvery()));
        payload.put("loanTermFrequencyType", product.repaymentFrequencyType());
        payload.put("interestType", product.interestType());
        payload.put("interestCalculationPeriodType", product.interestCalculationPeriodType());
        payload.put("interestRatePerPeriod", product.interestRatePerPeriod());
        payload.put("amortizationType", product.amortizationType());
        payload.put("transactionProcessingStrategyCode", transactionProcessingStrategyCode);
        payload.put("submittedOnDate", today()); payload.put("expectedDisbursementDate", today());
        payload.put("dateFormat", properties.dateFormat()); payload.put("locale", properties.locale());
        return extractResourceId(post("/loans", tenant, payload));
    }
    @Override
    public void activateLoan(Tenant tenant, LoanRequestApplication application) {
        try (LoggingContext.Scope ignored = LoggingContext.withTenantAndApplication(tenant.getId(), application.getId())) {
            String fineractLoanId = application.getFineractLoanId();
            log.info("Approving and disbursing Fineract loan fineractLoanId={} tenantFineractId={}", fineractLoanId, tenant.getFineractTenantId());

            LoanSummary initial = getLoanSummary(tenant, fineractLoanId);
            if (initial.active()) {
                log.info("Fineract loan is already active fineractLoanId={} statusCode={}", fineractLoanId, initial.statusCode());
                return;
            }

            if (!isApprovedStatus(initial.statusCode())) {
                Map<String, Object> approvePayload = new LinkedHashMap<>();
                approvePayload.put("approvedOnDate", today());
                approvePayload.put("dateFormat", properties.dateFormat());
                approvePayload.put("locale", properties.locale());
                post("/loans/%s?command=approve".formatted(fineractLoanId), tenant, approvePayload);
                log.info("Approved Fineract loan fineractLoanId={}", fineractLoanId);
            } else {
                log.info("Skipping Fineract approve because loan is already approved fineractLoanId={} statusCode={}", fineractLoanId, initial.statusCode());
            }

            LoanSummary afterApprove = getLoanSummary(tenant, fineractLoanId);
            if (!afterApprove.active()) {
                if (application.getApprovedAmount() == null) {
                    throw new BadRequestException("Approved amount is required before Fineract loan disbursement");
                }
                Map<String, Object> disbursePayload = new LinkedHashMap<>();
                disbursePayload.put("actualDisbursementDate", today());
                disbursePayload.put("transactionAmount", application.getApprovedAmount());
                disbursePayload.put("dateFormat", properties.dateFormat());
                disbursePayload.put("locale", properties.locale());
                post("/loans/%s?command=disburse".formatted(fineractLoanId), tenant, disbursePayload);
                log.info("Disbursed Fineract loan fineractLoanId={} transactionAmount={}", fineractLoanId, application.getApprovedAmount());
            }

            LoanSummary finalSummary = getLoanSummary(tenant, fineractLoanId);
            if (!finalSummary.active()) {
                throw new BadRequestException("Fineract loan did not become active after approve/disburse");
            }
            log.info("Fineract loan is active fineractLoanId={} statusCode={}", fineractLoanId, finalSummary.statusCode());
        }
    }

    @Override
    public LoanSummary getLoanSummary(Tenant tenant, String fineractLoanId) {
        Object response = restClient.get()
                .uri("/loans/{loanId}", fineractLoanId)
                .headers(headers -> applyHeaders(headers, tenant))
                .retrieve()
                .body(Object.class);
        if (response instanceof Map<?, ?> map) {
            Object statusValue = map.get("status");
            if (statusValue instanceof Map<?, ?> statusMap) {
                boolean active = Boolean.TRUE.equals(statusMap.get("active"));
                String statusCode = text(statusMap.get("code"));
                return new LoanSummary(fineractLoanId, active, statusCode);
            }
        }
        return new LoanSummary(fineractLoanId, false, null);
    }

    @Override
    public LoanPage fetchLoansPage(Tenant tenant, int offset, int limit) {
        Object response = restClient.get()
                .uri(uriBuilder -> uriBuilder.path("/loans")
                        .queryParam("offset", offset)
                        .queryParam("limit", limit)
                        .build())
                .headers(headers -> applyHeaders(headers, tenant))
                .retrieve()
                .body(Object.class);
        List<Map<String, Object>> items = extractItems(response, "pageItems", "content", "loans");
        List<LoanPageItem> loans = items.stream()
                .map(this::toLoanPageItem)
                .toList();
        boolean hasNext = loans.size() >= limit;
        return new LoanPage(loans, offset, limit, hasNext);
    }

    @Override
    public LoanCollectionsSnapshot fetchLoanCollectionsSnapshot(Tenant tenant, String fineractLoanId) {
        Object response = restClient.get()
                .uri("/loans/{loanId}?associations=repaymentSchedule", fineractLoanId)
                .headers(headers -> applyHeaders(headers, tenant))
                .retrieve()
                .body(Object.class);
        if (!(response instanceof Map<?, ?> map)) {
            return new LoanCollectionsSnapshot(fineractLoanId, false, false, null, 0, null, List.of());
        }
        Map<?, ?> status = map.get("status") instanceof Map<?, ?> statusMap ? statusMap : Map.of();
        boolean active = Boolean.TRUE.equals(status.get("active"));
        Object repaymentScheduleValue = map.get("repaymentSchedule");
        List<InstallmentSnapshot> installments = new ArrayList<>();
        LocalDate oldestOverdueDate = null;
        LocalDate nextDueDate = null;
        LocalDate today = LocalDate.now();
        if (repaymentScheduleValue instanceof Map<?, ?> repaymentSchedule
                && repaymentSchedule.get("periods") instanceof List<?> periods) {
            int index = 0;
            for (Object item : periods) {
                if (!(item instanceof Map<?, ?> period)) {
                    continue;
                }
                index++;
                LocalDate dueDate = localDate(period.get("dueDate"));
                if (dueDate == null) {
                    continue;
                }
                BigDecimal dueAmount = decimal(firstNonNull(
                        period.get("totalDueForPeriod"),
                        period.get("totalOriginalDueForPeriod"),
                        period.get("totalInstallmentAmountForPeriod")));
                BigDecimal paidAmount = decimal(firstNonNull(
                        period.get("totalPaidForPeriod"),
                        period.get("totalPaidInAdvanceForPeriod"),
                        period.get("totalPaidLateForPeriod")));
                BigDecimal outstandingAmount = resolveInstallmentOutstandingAmount(period, dueAmount, paidAmount);
                boolean fullyPaid = Boolean.TRUE.equals(period.get("complete"))
                        || Boolean.TRUE.equals(period.get("fullyPaid"))
                        || (outstandingAmount != null && outstandingAmount.compareTo(BigDecimal.ZERO) <= 0);
                boolean overdue = !fullyPaid && dueDate.isBefore(today);
                if (!fullyPaid
                        && nextDueDate == null
                        && !dueDate.isBefore(today)
                        && hasMeaningfulAmountDue(dueAmount, outstandingAmount)) {
                    nextDueDate = dueDate;
                }
                if (overdue && (oldestOverdueDate == null || dueDate.isBefore(oldestOverdueDate))) {
                    oldestOverdueDate = dueDate;
                }
                installments.add(new InstallmentSnapshot(
                        index,
                        dueDate,
                        dueAmount,
                        paidAmount,
                        outstandingAmount,
                        overdue,
                        fullyPaid));
            }
        }
        boolean hasOverdue = oldestOverdueDate != null;
        long daysOverdue = hasOverdue ? ChronoUnit.DAYS.between(oldestOverdueDate, today) : 0;
        return new LoanCollectionsSnapshot(
                fineractLoanId,
                active,
                hasOverdue,
                oldestOverdueDate,
                daysOverdue,
                nextDueDate,
                installments);
    }

    @Override
    public List<LoanRepayment> fetchLoanRepayments(Tenant tenant, String fineractLoanId) {
        log.info("Fetching Fineract loan repayments fineractLoanId={} tenantFineractId={}", fineractLoanId, tenant.getFineractTenantId());
        Object response = restClient.get()
                .uri("/loans/{loanId}/transactions", fineractLoanId)
                .headers(headers -> applyHeaders(headers, tenant))
                .retrieve()
                .body(Object.class);
        List<Map<String, Object>> items = extractItems(response, "content", "pageItems", "transactions");
        List<LoanRepayment> repayments = items.stream()
                .filter(this::isRepaymentTransaction)
                .map(this::toLoanRepayment)
                .toList();
        log.info("Fetched {} Fineract loan repayments fineractLoanId={}", repayments.size(), fineractLoanId);
        return repayments;
    }

    @Override
    public RepaymentSchedule fetchLoanRepaymentSchedule(Tenant tenant, String fineractLoanId) {
        log.info("Fetching Fineract repayment schedule fineractLoanId={} tenantFineractId={}", fineractLoanId, tenant.getFineractTenantId());
        Object response = restClient.get()
                .uri("/loans/{loanId}?associations=repaymentSchedule", fineractLoanId)
                .headers(headers -> applyHeaders(headers, tenant))
                .retrieve()
                .body(Object.class);
        if (!(response instanceof Map<?, ?> map) || !(map.get("repaymentSchedule") instanceof Map<?, ?> repaymentSchedule)) {
            throw new NotFoundException("Fineract repayment schedule not found");
        }
        return toRepaymentSchedule((Map<String, Object>) repaymentSchedule);
    }

    @Override
    public JournalEntryPage fetchJournalEntries(Tenant tenant, JournalEntryQuery query) {
        log.info("Fetching Fineract journal entries tenantFineractId={} transactionId={} loanId={}",
                tenant.getFineractTenantId(),
                query.transactionId(),
                query.loanId());
        Object response = restClient.get()
                .uri(uriBuilder -> {
                    var builder = uriBuilder.path("/journalentries");
                    if (query.offset() != null) {
                        builder.queryParam("offset", query.offset());
                    }
                    if (query.limit() != null) {
                        builder.queryParam("limit", query.limit());
                    }
                    if (query.orderBy() != null && !query.orderBy().isBlank()) {
                        builder.queryParam("orderBy", query.orderBy().trim());
                    }
                    if (query.sortBy() != null && !query.sortBy().isBlank()) {
                        builder.queryParam("sortBy", query.sortBy().trim());
                    }
                    if (query.officeId() != null) {
                        builder.queryParam("officeId", query.officeId());
                    }
                    if (query.glAccountId() != null) {
                        builder.queryParam("glAccountId", query.glAccountId());
                    }
                    if (query.manualEntriesOnly() != null) {
                        builder.queryParam("manualEntriesOnly", query.manualEntriesOnly());
                    }
                    if (query.fromDate() != null) {
                        builder.queryParam("fromDate", query.fromDate());
                    }
                    if (query.toDate() != null) {
                        builder.queryParam("toDate", query.toDate());
                    }
                    if (query.transactionId() != null && !query.transactionId().isBlank()) {
                        builder.queryParam("transactionId", query.transactionId().trim());
                    }
                    if (query.transactionDetails() != null) {
                        builder.queryParam("transactionDetails", query.transactionDetails());
                    }
                    if (query.runningBalance() != null) {
                        builder.queryParam("runningBalance", query.runningBalance());
                    }
                    if (query.loanId() != null) {
                        builder.queryParam("loanId", query.loanId());
                    }
                    return builder.build();
                })
                .headers(headers -> applyHeaders(headers, tenant))
                .retrieve()
                .body(Object.class);
        if (!(response instanceof Map<?, ?> map)) {
            return new JournalEntryPage(0, List.of());
        }
        Integer totalFilteredRecords = integer(map.get("totalFilteredRecords"));
        List<JournalEntry> entries = extractItems(response, "pageItems", "content", "journalEntries").stream()
                .map(this::toJournalEntry)
                .toList();
        return new JournalEntryPage(totalFilteredRecords == null ? entries.size() : totalFilteredRecords, entries);
    }

    @Override
    public OverdueLoanReport fetchOverdueLoanReport(Tenant tenant, OverdueLoanReportQuery query) {
        int officeId = query.officeId() == null ? properties.defaultOfficeId() : query.officeId();
        int loanOfficerId = query.loanOfficerId() == null ? -1 : query.loanOfficerId();
        int fromAmount = query.fromAmount() == null ? 0 : query.fromAmount();
        int toAmount = query.toAmount() == null ? 0 : query.toAmount();
        int overdueFromDays = query.overdueFromDays() == null ? 1 : query.overdueFromDays();
        int overdueToDays = query.overdueToDays() == null ? 30 : query.overdueToDays();
        log.info("Fetching Fineract overdue loans report tenantFineractId={} officeId={} loanOfficerId={} overdueFromDays={} overdueToDays={}",
                tenant.getFineractTenantId(),
                officeId,
                loanOfficerId,
                overdueFromDays,
                overdueToDays);
        Object response = restClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/runreports/{reportName}")
                        .queryParam("R_officeId", officeId)
                        .queryParam("R_loanOfficerId", loanOfficerId)
                        .queryParam("R_fromX", fromAmount)
                        .queryParam("R_toY", toAmount)
                        .queryParam("R_overdueX", overdueFromDays)
                        .queryParam("R_overdueY", overdueToDays)
                        .build(OVERDUE_LOANS_REPORT_NAME))
                .headers(headers -> applyHeaders(headers, tenant))
                .retrieve()
                .body(Object.class);
        return toOverdueLoanReport(response, new OverdueLoanReportQuery(
                officeId,
                loanOfficerId,
                fromAmount,
                toAmount,
                overdueFromDays,
                overdueToDays));
    }

    @Override
    public String postLoanRepayment(Tenant tenant, String fineractLoanId, LoanRepaymentRequest request) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("dateFormat", "dd MMMM yyyy");
        payload.put("locale", "en");
        payload.put("transactionDate", request.transactionDate());
        payload.put("transactionAmount", request.transactionAmount());
        payload.put("paymentTypeId", request.paymentTypeId());
        payload.put("note", request.note());
        payload.put("accountNumber", request.accountNumber());
        payload.put("checkNumber", request.checkNumber());
        payload.put("routingCode", request.routingCode());
        payload.put("receiptNumber", request.receiptNumber());
        payload.put("bankNumber", request.bankNumber());
        Map<?, ?> response = post("/loans/%s/transactions?command=repayment".formatted(fineractLoanId), tenant, payload);
        return extractResourceId(response);
    }

    private Map<?, ?> post(String path, Tenant tenant, Map<String, Object> payload) {
        try {
            return restClient.post()
                    .uri(path)
                    .headers(headers -> applyHeaders(headers, tenant))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .body(Map.class);
        } catch (RestClientException ex) {
            log.error(
                    "Fineract POST failed tenantId={} tenantFineractId={} path={} message={}",
                    tenant.getId(),
                    tenant.getFineractTenantId(),
                    path,
                    ex.getMessage(),
                    ex);
            throw ex;
        }
    }

    private Object put(String path, Tenant tenant, Map<String, Object> payload) {
        try {
            return restClient.put()
                    .uri(path)
                    .headers(headers -> applyHeaders(headers, tenant))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .body(Object.class);
        } catch (RestClientException ex) {
            log.error(
                    "Fineract PUT failed tenantId={} tenantFineractId={} path={} message={}",
                    tenant.getId(),
                    tenant.getFineractTenantId(),
                    path,
                    ex.getMessage(),
                    ex);
            throw ex;
        }
    }

    private List<Map<String, Object>> extractItems(Object response, String... keys) {
        List<Map<String, Object>> items = new ArrayList<>();
        if (response instanceof List<?> list) {
            addMaps(items, list);
            return items;
        }
        if (response instanceof Map<?, ?> map) {
            for (String key : keys) {
                Object value = map.get(key);
                if (value instanceof List<?> list) {
                    addMaps(items, list);
                    if (!items.isEmpty()) {
                        return items;
                    }
                }
            }
        }
        return items;
    }

    private void addMaps(List<Map<String, Object>> items, List<?> list) {
        for (Object item : list) {
            if (item instanceof Map<?, ?> map) {
                items.add((Map<String, Object>) map);
            }
        }
    }

    private void applyHeaders(HttpHeaders headers, Tenant tenant) {
        String credentials = properties.username() + ":" + properties.password();
        headers.set(HttpHeaders.AUTHORIZATION, "Basic " + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8)));

        if (tenant.getFineractTenantId() == null || tenant.getFineractTenantId().isBlank())
            throw new BadRequestException("Tenant Fineract routing is not configured");
        headers.set("Fineract-Platform-TenantId", tenant.getFineractTenantId().trim());
        headers.setAccept(List.of(MediaType.APPLICATION_JSON));
    }

    private String extractResourceId(Map<?, ?> response) {
        Object resourceId = response == null ? null : response.get("resourceId");
        if (resourceId == null) {
            throw new BadRequestException("Fineract response did not include a resourceId");
        }
        return String.valueOf(resourceId);
    }

    private FineractLoanProduct toLoanProduct(Map<String, Object> item) {
        return new FineractLoanProduct(
                String.valueOf(item.get("id")),
                text(item.get("name")),
                text(item.get("shortName")),
                decimal(item.get("minPrincipal")),
                decimal(item.get("maxPrincipal")),
                integer(item.get("minNumberOfRepayments")),
                integer(item.get("maxNumberOfRepayments")),
                integer(item.get("loanType")),
                integer(item.get("interestType")),
                integer(item.get("interestCalculationPeriodType")),
                decimal(item.get("interestRatePerPeriod")),
                integer(item.get("amortizationType")),
                integer(item.get("interestRateFrequencyType")),
                integer(item.get("repaymentEvery")),
                integer(item.get("repaymentFrequencyType")),
                integer(item.get("numberOfRepayments")),
                currencyCode(item.get("currency")),
                Boolean.TRUE.equals(item.getOrDefault("active", Boolean.TRUE)));
    }

    private FineractClient toClient(Map<String, Object> item) {
        Map<?, ?> status = item.get("status") instanceof Map<?, ?> statusMap ? statusMap : Map.of();
        return new FineractClient(
                text(item.get("id")),
                text(item.get("accountNo")),
                text(item.get("externalId")),
                text(status.get("value")),
                Boolean.TRUE.equals(item.get("active")) || Boolean.TRUE.equals(status.get("active")),
                text(item.get("firstname")),
                text(item.get("middlename")),
                text(item.get("lastname")),
                text(item.get("displayName")),
                text(item.get("mobileNo")),
                text(item.get("officeName")));
    }

    private LoanPageItem toLoanPageItem(Map<String, Object> item) {
        Map<?, ?> status = item.get("status") instanceof Map<?, ?> statusMap ? statusMap : Map.of();
        boolean active = Boolean.TRUE.equals(status.get("active")) || Boolean.TRUE.equals(item.get("active"));
        return new LoanPageItem(
                text(item.get("id")),
                active,
                text(status.get("code")));
    }

    private LoanRepayment toLoanRepayment(Map<String, Object> item) {
        Map<?, ?> type = item.get("type") instanceof Map<?, ?> typeMap ? typeMap : Map.of();
        return new LoanRepayment(
                text(item.get("id")),
                instant(item.get("date")),
                decimal(item.get("amount")),
                decimal(item.get("principalPortion")),
                decimal(item.get("interestPortion")),
                decimal(item.get("feeChargesPortion")),
                decimal(item.get("penaltyChargesPortion")),
                decimal(item.get("overpaymentPortion")),
                decimal(item.get("outstandingLoanBalance")),
                Boolean.TRUE.equals(item.get("manuallyReversed")) || Boolean.TRUE.equals(item.get("reversed")),
                text(type.get("code")),
                text(type.get("value")));
    }

    private RepaymentSchedule toRepaymentSchedule(Map<String, Object> item) {
        RepaymentScheduleCurrency currency = item.get("currency") instanceof Map<?, ?> currencyMap
                ? toRepaymentScheduleCurrency((Map<String, Object>) currencyMap)
                : null;
        List<RepaymentSchedulePeriod> periods = new ArrayList<>();
        Object periodsValue = item.get("periods");
        if (periodsValue instanceof List<?> list) {
            for (Object entry : list) {
                if (entry instanceof Map<?, ?> map) {
                    periods.add(toRepaymentSchedulePeriod((Map<String, Object>) map));
                }
            }
        }
        return new RepaymentSchedule(
                currency,
                integer(item.get("loanTermInDays")),
                decimal(item.get("totalPrincipalDisbursed")),
                decimal(item.get("totalPrincipalExpected")),
                decimal(item.get("totalPrincipalPaid")),
                decimal(item.get("totalInterestCharged")),
                decimal(item.get("totalFeeChargesCharged")),
                decimal(item.get("totalPenaltyChargesCharged")),
                decimal(item.get("totalWaived")),
                decimal(item.get("totalWrittenOff")),
                decimal(item.get("totalRepaymentExpected")),
                decimal(item.get("totalRepayment")),
                decimal(item.get("totalPaidInAdvance")),
                decimal(item.get("totalPaidLate")),
                decimal(item.get("totalOutstanding")),
                decimal(item.get("totalCredits")),
                periods);
    }

    private RepaymentScheduleCurrency toRepaymentScheduleCurrency(Map<String, Object> item) {
        return new RepaymentScheduleCurrency(
                text(item.get("code")),
                text(item.get("name")),
                integer(item.get("decimalPlaces")),
                integer(item.get("inMultiplesOf")),
                text(item.get("displaySymbol")),
                text(item.get("nameCode")),
                text(item.get("displayLabel")));
    }

    private RepaymentSchedulePeriod toRepaymentSchedulePeriod(Map<String, Object> item) {
        return new RepaymentSchedulePeriod(
                integer(item.get("period")),
                localDate(item.get("fromDate")),
                localDate(item.get("dueDate")),
                bool(item.get("complete")),
                integer(item.get("daysInPeriod")),
                decimal(item.get("principalDisbursed")),
                decimal(item.get("principalOriginalDue")),
                decimal(item.get("principalDue")),
                decimal(item.get("principalPaid")),
                decimal(item.get("principalWrittenOff")),
                decimal(item.get("principalOutstanding")),
                decimal(item.get("principalLoanBalanceOutstanding")),
                decimal(item.get("interestOriginalDue")),
                decimal(item.get("interestDue")),
                decimal(item.get("interestPaid")),
                decimal(item.get("interestWaived")),
                decimal(item.get("interestWrittenOff")),
                decimal(item.get("interestOutstanding")),
                decimal(item.get("feeChargesDue")),
                decimal(item.get("feeChargesPaid")),
                decimal(item.get("feeChargesWaived")),
                decimal(item.get("feeChargesWrittenOff")),
                decimal(item.get("feeChargesOutstanding")),
                decimal(item.get("penaltyChargesDue")),
                decimal(item.get("penaltyChargesPaid")),
                decimal(item.get("penaltyChargesWaived")),
                decimal(item.get("penaltyChargesWrittenOff")),
                decimal(item.get("penaltyChargesOutstanding")),
                decimal(item.get("totalOriginalDueForPeriod")),
                decimal(item.get("totalDueForPeriod")),
                decimal(item.get("totalPaidForPeriod")),
                decimal(item.get("totalPaidInAdvanceForPeriod")),
                decimal(item.get("totalPaidLateForPeriod")),
                decimal(item.get("totalWaivedForPeriod")),
                decimal(item.get("totalWrittenOffForPeriod")),
                decimal(item.get("totalOutstandingForPeriod")),
                decimal(item.get("totalOverdue")),
                decimal(item.get("totalActualCostOfLoanForPeriod")),
                decimal(item.get("totalInstallmentAmountForPeriod")),
                decimal(item.get("totalCredits")),
                decimal(item.get("totalAccruedInterest")),
                bool(item.get("downPaymentPeriod")));
    }

    private OverdueLoanReport toOverdueLoanReport(Object response, OverdueLoanReportQuery query) {
        if (!(response instanceof Map<?, ?> map)) {
            return new OverdueLoanReport(query, List.of());
        }
        Map<String, Integer> columnIndexes = resolveColumnIndexes(map.get("columnHeaders"));
        Object dataValue = map.get("data");
        if (!(dataValue instanceof List<?> rows) || columnIndexes.isEmpty()) {
            return new OverdueLoanReport(query, List.of());
        }
        List<OverdueLoanReportItem> items = new ArrayList<>();
        for (Object rowEntry : rows) {
            if (rowEntry instanceof Map<?, ?> rowMap) {
                OverdueLoanReportItem item = toOverdueLoanReportItem((Map<String, Object>) rowMap, columnIndexes);
                if (item != null) {
                    items.add(item);
                }
            }
        }
        return new OverdueLoanReport(query, items);
    }

    private Map<String, Integer> resolveColumnIndexes(Object headersValue) {
        Map<String, Integer> indexes = new LinkedHashMap<>();
        if (!(headersValue instanceof List<?> headers)) {
            return indexes;
        }
        for (int index = 0; index < headers.size(); index++) {
            Object headerValue = headers.get(index);
            if (headerValue instanceof Map<?, ?> headerMap) {
                String columnName = text(headerMap.get("columnName"));
                if (columnName != null && !columnName.isBlank()) {
                    indexes.put(columnName, index);
                }
            }
        }
        return indexes;
    }

    private OverdueLoanReportItem toOverdueLoanReportItem(Map<String, Object> item, Map<String, Integer> columnIndexes) {
        Object rowValue = item.get("row");
        if (!(rowValue instanceof List<?> row)) {
            return null;
        }
        return new OverdueLoanReportItem(
                longValue(valueAt(row, columnIndexes, "id")),
                text(valueAt(row, columnIndexes, "firstName")),
                text(valueAt(row, columnIndexes, "middleName")),
                text(valueAt(row, columnIndexes, "lastName")),
                text(valueAt(row, columnIndexes, "fullName")),
                text(valueAt(row, columnIndexes, "mobileNo")),
                decimal(valueAt(row, columnIndexes, "loanAmount")),
                decimal(valueAt(row, columnIndexes, "loanOutstanding")),
                decimal(valueAt(row, columnIndexes, "loanDisbursed")),
                localDate(valueAt(row, columnIndexes, "paymentDueDate")),
                decimal(valueAt(row, columnIndexes, "totalDue")),
                decimal(valueAt(row, columnIndexes, "totalOverdue")),
                longValue(valueAt(row, columnIndexes, "officeNumber")),
                text(valueAt(row, columnIndexes, "loanAccountId")),
                text(valueAt(row, columnIndexes, "guarantorLastName")),
                integer(valueAt(row, columnIndexes, "numberOfGuarantors")),
                text(valueAt(row, columnIndexes, "groupName")));
    }

    private Object valueAt(List<?> row, Map<String, Integer> columnIndexes, String columnName) {
        Integer index = columnIndexes.get(columnName);
        if (index == null || index < 0 || index >= row.size()) {
            return null;
        }
        return row.get(index);
    }

    private JournalEntry toJournalEntry(Map<String, Object> item) {
        Set<String> knownKeys = new HashSet<>(Set.of(
                "id",
                "officeId",
                "officeName",
                "glAccountName",
                "glAccountId",
                "glAccountCode",
                "glAccountType",
                "transactionDate",
                "entryType",
                "amount",
                "transactionId",
                "manualEntry",
                "entityType",
                "entityId",
                "createdByUserId",
                "createdDate",
                "createdByUserName",
                "reversed",
                "runningBalance"));
        Map<String, Object> additionalDetails = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : item.entrySet()) {
            if (!knownKeys.contains(entry.getKey())) {
                additionalDetails.put(entry.getKey(), entry.getValue());
            }
        }
        return new JournalEntry(
                longValue(item.get("id")),
                integer(item.get("officeId")),
                text(item.get("officeName")),
                text(item.get("glAccountName")),
                longValue(item.get("glAccountId")),
                text(item.get("glAccountCode")),
                codeValue(item.get("glAccountType")),
                localDate(item.get("transactionDate")),
                codeValue(item.get("entryType")),
                decimal(item.get("amount")),
                text(item.get("transactionId")),
                bool(item.get("manualEntry")),
                codeValue(item.get("entityType")),
                longValue(item.get("entityId")),
                longValue(item.get("createdByUserId")),
                localDate(item.get("createdDate")),
                text(item.get("createdByUserName")),
                bool(item.get("reversed")),
                decimal(item.get("runningBalance")),
                additionalDetails.isEmpty() ? Map.of() : additionalDetails);
    }

    private JournalEntryCodeValue codeValue(Object value) {
        if (!(value instanceof Map<?, ?> map)) {
            return null;
        }
        return new JournalEntryCodeValue(
                integer(map.get("id")),
                text(map.get("code")),
                text(map.get("value")));
    }

    private boolean isRepaymentTransaction(Map<String, Object> item) {
        Object typeValue = item.get("type");
        if (typeValue instanceof Map<?, ?> map) {
            String code = text(map.get("code"));
            String value = text(map.get("value"));
            return containsIgnoreCase(code, "repayment") || containsIgnoreCase(value, "repayment");
        }
        return false;
    }

    private String today() {
        return LocalDate.now().format(DateTimeFormatter.ofPattern(properties.dateFormat()));
    }

    private String date(java.time.Instant instant) {
        return LocalDateTime.ofInstant(instant, ZoneOffset.UTC).toLocalDate().format(DateTimeFormatter.ofPattern(properties.dateFormat()));
    }

    private String text(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private BigDecimal decimal(Object value) {
        return value == null ? null : new BigDecimal(String.valueOf(value));
    }

    private boolean hasMeaningfulAmountDue(BigDecimal dueAmount, BigDecimal outstandingAmount) {
        if (outstandingAmount != null) {
            return outstandingAmount.compareTo(BigDecimal.ZERO) > 0;
        }
        if (dueAmount != null) {
            return dueAmount.compareTo(BigDecimal.ZERO) > 0;
        }
        return false;
    }

    private BigDecimal resolveInstallmentOutstandingAmount(
            Map<?, ?> period,
            BigDecimal dueAmount,
            BigDecimal paidAmount) {
        BigDecimal periodOutstandingAmount = decimal(period.get("totalOutstandingForPeriod"));
        if (periodOutstandingAmount != null) {
            return periodOutstandingAmount;
        }
        if (dueAmount != null && paidAmount != null) {
            BigDecimal calculatedOutstanding = dueAmount.subtract(paidAmount);
            return calculatedOutstanding.compareTo(BigDecimal.ZERO) > 0 ? calculatedOutstanding : BigDecimal.ZERO;
        }
        return null;
    }

    private Object firstNonNull(Object... values) {
        for (Object value : values) {
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private Integer integer(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value instanceof Map<?, ?> map) {
            Object id = map.get("id");
            if (id == null) {
                return null;
            }
            if (id instanceof Number number) {
                return number.intValue();
            }
            return Integer.parseInt(String.valueOf(id));
        }
        return Integer.parseInt(String.valueOf(value));
    }

    private Long longValue(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value instanceof Map<?, ?> map) {
            Object id = map.get("id");
            if (id == null) {
                return null;
            }
            if (id instanceof Number number) {
                return number.longValue();
            }
            return Long.parseLong(String.valueOf(id));
        }
        return Long.parseLong(String.valueOf(value));
    }

    private String currencyCode(Object value) {
        if (value instanceof Map<?, ?> map) {
            Object code = map.get("code");
            return code == null ? null : String.valueOf(code);
        }
        return null;
    }

    private Instant instant(Object value) {
        if (value instanceof List<?> parts && parts.size() >= 3) {
            int year = integer(parts.get(0));
            int month = integer(parts.get(1));
            int day = integer(parts.get(2));
            return LocalDate.of(year, month, day).atStartOfDay().toInstant(ZoneOffset.UTC);
        }
        if (value instanceof String text && !text.isBlank()) {
            return LocalDate.parse(text.trim()).atStartOfDay().toInstant(ZoneOffset.UTC);
        }
        return null;
    }

    private LocalDate localDate(Object value) {
        if (value instanceof List<?> parts && parts.size() >= 3) {
            int year = integer(parts.get(0));
            int month = integer(parts.get(1));
            int day = integer(parts.get(2));
            return LocalDate.of(year, month, day);
        }
        if (value instanceof String text && !text.isBlank()) {
            return LocalDate.parse(text.trim());
        }
        return null;
    }

    private boolean containsIgnoreCase(String value, String fragment) {
        return value != null && value.toLowerCase().contains(fragment.toLowerCase());
    }

    private Boolean bool(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Boolean booleanValue) {
            return booleanValue;
        }
        return Boolean.parseBoolean(String.valueOf(value));
    }

    private boolean isApprovedStatus(String statusCode) {
        return containsIgnoreCase(statusCode, "approved") || containsIgnoreCase(statusCode, "active");
    }

    private int deriveLoanTermFrequency(Integer approvedTermMonths, int repaymentEvery, int numberOfRepayments) {
        int fallback = approvedTermMonths == null ? numberOfRepayments : approvedTermMonths;
        long suggested = (long) repaymentEvery * numberOfRepayments;
        return (int) Math.max(fallback, suggested);
    }

    private BigDecimal annualInterestRate(BigDecimal interestRatePerPeriod, Integer interestRateFrequencyType) {
        if (interestRatePerPeriod == null) {
            return BigDecimal.ZERO;
        }
        int multiplier = switch (interestRateFrequencyType == null ? 2 : interestRateFrequencyType) {
            case 0, 1 -> 365;
            case 2 -> 12;
            case 3 -> 52;
            case 4 -> 1;
            default -> 12;
        };
        return interestRatePerPeriod.multiply(BigDecimal.valueOf(multiplier));
    }
}








