package com.credvenn.stmt.analyzer.tests;

import com.credvenn.stmt.analyzer.core.*;
import com.credvenn.stmt.analyzer.core.AnalysisResult.*;
import com.credvenn.stmt.analyzer.core.analysis.NarrationClassifier;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.junit.jupiter.api.Assertions.*;

class IncludedReceiptsTest {
    @ParameterizedTest
    @CsvSource(delimiter='|',value={
        "CREDIT|Receive funds from SYN|Income|Personal receipts|P2P_RECEIPT|ELIGIBLE",
        "CREDIT|Funds received from 254719848748 - SYN|Income|Personal receipts|P2P_RECEIPT|ELIGIBLE",
        "CREDIT|Funds received from - SYN|Income|Personal receipts|P2P_RECEIPT|ELIGIBLE",
        "CREDIT|Business Payment from 300600 - SYN via API. Original conversation ID is SYN|Income|Business receipts|B2C_BUSINESS_PAYMENT|ELIGIBLE",
        "CREDIT|Business Payment to Pochi la Biashara from 7502525 - TENDE B2C|Income|Business receipts|B2C_BUSINESS_PAYMENT|ELIGIBLE",
        "CREDIT|Salary Payment from 504900 - SYN|Income|Salary-labelled receipts|B2C_SALARY_PAYMENT|ELIGIBLE",
        "CREDIT|Transfer from Bank 517819 - SYN to Customer via API|Income|Bank transfers in|BANK_TRANSFER_IN|ELIGIBLE",
        "CREDIT|Transfer from Archived Funds by M-PESA\\OdhiamboF|Income|Archived funds transfers|ARCHIVED_FUNDS_TRANSFER|ELIGIBLE",
        "CREDIT|Deposit of Funds at Agent Till 2011418 - SYN|Income|Cash deposits|CASH_DEPOSIT|ELIGIBLE",
        "CREDIT|PLB Merchant Business Deposit of Funds at Agent Till SYN|Income|Cash deposits|CASH_DEPOSIT|ELIGIBLE",
        "CREDIT|Offnet B2C Transfer by 966888 SYN via API|Income|Other-network receipts|OFFNET_RECEIPT|ELIGIBLE",
        "CREDIT|Receive International Zero Rated Transfer From 4133831 - SYN|Income|International remittances|INTERNATIONAL_REMITTANCE|ELIGIBLE",
        "CREDIT|Receive International Transfer From 3036635 - WAPI MONEY TRANSFER LTD|Income|International remittances|INTERNATIONAL_REMITTANCE|ELIGIBLE",
        "CREDIT|Receive International Transfer From 4020383 - EQUITY BANK IMT B2C ACCOUNT|Income|International remittances|INTERNATIONAL_REMITTANCE|ELIGIBLE",
        "CREDIT|Receive International Transfer From 838225 - CO-OP MTOs B2C|Income|International remittances|INTERNATIONAL_REMITTANCE|ELIGIBLE",
        "CREDIT|Promotion Payment from 3033815 - SYN|Income|Promotions and commissions|PROMOTION_PAYMENT|ELIGIBLE",
        "CREDIT|Merchant Customer Payment from 9541476 - SYN|Income|Merchant and small-business receipts|MERCHANT_BUSINESS_RECEIPT|ELIGIBLE",
        "CREDIT|Customer Payment to Small Business from - SYN|Income|Merchant and small-business receipts|MERCHANT_BUSINESS_RECEIPT|ELIGIBLE",
        "CREDIT|Small Business Payment to Customer via API from - SYN|Income|Merchant and small-business receipts|MERCHANT_BUSINESS_RECEIPT|ELIGIBLE",
        "CREDIT|Small Business Payment to Customer via OD from - SYN|Income|Merchant and small-business receipts|MERCHANT_BUSINESS_RECEIPT|ELIGIBLE",
        "CREDIT|Small Business Transfer to Other Small Business from - SYN|Income|Merchant and small-business receipts|MERCHANT_BUSINESS_RECEIPT|ELIGIBLE",
        "CREDIT|Customer Send Money to Micro SME Business received from - SYN|Income|Merchant and small-business receipts|MERCHANT_BUSINESS_RECEIPT|ELIGIBLE",
        "CREDIT|Merchant to Micro SME Payment via API from 5988234 - SYN|Income|Merchant and small-business receipts|MERCHANT_BUSINESS_RECEIPT|ELIGIBLE",
        "CREDIT|Small Business Withdrawal from Business Account to MPESA Account by - SYN|Transfers|Business account transfers|BUSINESS_ACCOUNT_TRANSFER|INELIGIBLE",
        "DEBIT|Small Business Withdrawal from Business Account to MPESA Account by - SYN|Transfers|Business account transfers|BUSINESS_ACCOUNT_TRANSFER|INELIGIBLE",
        "DEBIT|FI Organization Savings Clent Check Credit Limit Charge|Adjustments|Excluded charges|IGNORED_SAVINGS_CHECK_CHARGE|INELIGIBLE",
        "DEBIT|Send Money Reversal via API to - 254740***739 SYN|Adjustments|Reversal|REVERSAL_DEBIT|INELIGIBLE",
        "CREDIT|Send Money Reversal via API from - SYN|Adjustments|Reversal|REVERSAL_CREDIT|INELIGIBLE",
        "DEBIT|Deposit at Agent Till Reversal To 2040366 - SYN|Adjustments|Reversal|REVERSAL_DEBIT|INELIGIBLE",
        "DEBIT|Deposit at Agent Till Reversal To 2146079 - SYN|Adjustments|Reversal|REVERSAL_DEBIT|INELIGIBLE",
        "DEBIT|Small Business Buy Airtime for Self - SYN|Spending|Airtime|AIRTIME_PURCHASE|ELIGIBLE",
        "DEBIT|Small Business Payment to Customer - SYN|Spending|Unspecified merchant or bill outflow|UNSPECIFIED_SPENDING|ELIGIBLE",
        "CREDIT|KCB M-PESA Withdraw|Transfers|Savings withdrawals|SAVINGS_WITHDRAWAL|INELIGIBLE",
        "CREDIT|M-Shwari Withdraw|Transfers|Savings withdrawals|SAVINGS_WITHDRAWAL|INELIGIBLE",
        "DEBIT|KCB M-PESA Deposit|Transfers|Savings deposits|SAVINGS_DEPOSIT|INELIGIBLE",
        "DEBIT|M-Shwari Deposit|Transfers|Savings deposits|SAVINGS_DEPOSIT|INELIGIBLE",
        "DEBIT|Savings Contribution|Transfers|Savings deposits|SAVINGS_DEPOSIT|INELIGIBLE",
        "DEBIT|Unit Trust Invest To 4145555 - ZIIDI MMF by M-PESA\\UnitTrust|Transfers|Savings deposits|SAVINGS_DEPOSIT|INELIGIBLE",
        "CREDIT|Salary Payment from 546476 - SYN via API|Loans|Disbursement - other lender|LOAN_DISBURSEMENT|INELIGIBLE",
        "CREDIT|Business Payment from 979988 - SYN via API|Loans|Disbursement - other lender|LOAN_DISBURSEMENT|INELIGIBLE",
        "CREDIT|Funds received from Business 3031389 - SYN|Loans|Disbursement - other lender|LOAN_DISBURSEMENT|INELIGIBLE",
        "CREDIT|Salary Payment from 4033285 - SYN|Loans|Disbursement - other lender|LOAN_DISBURSEMENT|INELIGIBLE",
        "CREDIT|Business Payment from 3028197 - SYN|Loans|Disbursement - other lender|LOAN_DISBURSEMENT|INELIGIBLE",
        "CREDIT|Business Payment from 733755 - SYN|Loans|Disbursement - other lender|LOAN_DISBURSEMENT|INELIGIBLE",
        "CREDIT|M-Shwari Loan Disburse|Loans|Disbursement - M-Shwari|LOAN_DISBURSEMENT|INELIGIBLE",
        "DEBIT|Pay Bill Fuliza M-Pesa to 323458 - SYN|Loans|Repayment - Sun King|LOAN_REPAYMENT|ELIGIBLE",
        "DEBIT|Pay Bill to 323458 - SYN|Loans|Repayment - Sun King|LOAN_REPAYMENT|ELIGIBLE",
        "DEBIT|KCB M-PESA Loan Repayment|Loans|Repayment - KCB M-Pesa|LOAN_REPAYMENT|ELIGIBLE",
        "DEBIT|Pay Bill to 650880 - SYN|Loans|Repayment - other lender|LOAN_REPAYMENT|ELIGIBLE",
        "DEBIT|Merchant Payment to 6010640 - SYN|Loans|Repayment - other lender|LOAN_REPAYMENT|ELIGIBLE",
        "DEBIT|Pay Bill to 7034211 - SYN|Loans|Repayment - other lender|LOAN_REPAYMENT|ELIGIBLE",
        "DEBIT|Pay Bill to 333222 - SYN|Loans|Repayment - other lender|LOAN_REPAYMENT|ELIGIBLE",
        "DEBIT|Pay Bill to 4087825 - SYN|Loans|Repayment - other lender|LOAN_REPAYMENT|ELIGIBLE",
        "DEBIT|Pay Bill to 979988 - SYN|Loans|Repayment - other lender|LOAN_REPAYMENT|ELIGIBLE",
        "DEBIT|Customer Withdrawal At Agent Till 386106 - SYN Next to Faulu Microfinance|Transfers|Cash withdrawals|CASH_WITHDRAWAL|INELIGIBLE",
        "DEBIT|Small Business Withdrawal At Agent Till 2005267 - SYN|Transfers|Cash withdrawals|CASH_WITHDRAWAL|INELIGIBLE",
        "DEBIT|Customer Withdrawal at Agent Till with Fuliza to 463251 - SYN opp yehu micro fin|Transfers|Cash withdrawals|CASH_WITHDRAWAL|INELIGIBLE",
        "DEBIT|Small Business Withdrawal from MPESA Account to Business Account by - SYN|Transfers|Business account transfers|BUSINESS_ACCOUNT_TRANSFER|INELIGIBLE",
        "CREDIT|Small Business Withdrawal from MPESA Account to Business Account by - SYN|Transfers|Business account transfers|BUSINESS_ACCOUNT_TRANSFER|INELIGIBLE",
        "DEBIT|Offnet C2B Transfer to SYN|Transfers|Other-network transfers out|OFFNET_TRANSFER|INELIGIBLE",
        "DEBIT|Customer Transfer to 254768620337 - SYN|Transfers|Personal transfers out|P2P_TRANSFER|INELIGIBLE",
        "DEBIT|Customer Transfer to - SYN|Transfers|Personal transfers out|P2P_TRANSFER|INELIGIBLE",
        "DEBIT|Customer Payment to Small Business to - SYN|Spending|Small-business payments - unspecified|MICRO_SME_PAYMENT|ELIGIBLE",
        "DEBIT|Customer Payment to Small Business to 254113074227 - SYN|Spending|Small-business payments - unspecified|MICRO_SME_PAYMENT|ELIGIBLE",
        "DEBIT|Airtime Purchase|Spending|Airtime|AIRTIME_PURCHASE|ELIGIBLE",
        "DEBIT|Customer Bundle Purchase to SYN|Spending|Mobile data and bundles|MOBILE_DATA_PURCHASE|ELIGIBLE",
        "DEBIT|Card Pay Bill Online to 903470 - M-PESA GlobalPay Acc. SUMMIT FITNESS BAMBURI|Spending|Unspecified merchant or bill outflow|UNSPECIFIED_SPENDING|ELIGIBLE",
        "DEBIT|Card Pay Bill Online to 903470 - M-PESA GlobalPay Acc. CONTABO* HOLD ONLY|Adjustments|Authorization holds|GLOBALPAY_AUTHORIZATION_HOLD|INELIGIBLE",
        "DEBIT|Recharge for Customer to 150501SAFARICOMHOME by - SYN|Spending|Home internet|HOME_INTERNET_PAYMENT|ELIGIBLE",
        "DEBIT|Pay Bill Charge|Spending|Transaction fees|TRANSACTION_FEE|ELIGIBLE",
        "DEBIT|Pay Merchant Charge|Spending|Transaction fees|TRANSACTION_FEE|ELIGIBLE",
        "DEBIT|Withdrawal Charge|Spending|Transaction fees|TRANSACTION_FEE|ELIGIBLE",
        "DEBIT|Pay Bill to 4990390 - SYN|Spending|Unspecified merchant or bill outflow|UNSPECIFIED_SPENDING|ELIGIBLE",
        "DEBIT|Merchant Payment to 1234567 - SYN ENTERPRISES|Spending|Unspecified merchant or bill outflow|UNSPECIFIED_SPENDING|ELIGIBLE"
    })
    void newFamiliesAndOverrides(Direction direction,String narration,String main,String sub,String purpose,BalanceEligibility eligibility) {
        for(String text:new String[]{narration,"  "+narration.toLowerCase().replace(" ","\n ")+"  "}) {
            var c=new NarrationClassifier().classify(direction,text);
            assertEquals(main,c.mainCategory());assertEquals(sub,c.subCategory());assertEquals(purpose,c.purposeClassification());
            assertEquals(eligibility,c.balanceEligibility());
        }
    }
    @Test void unrelatedHomeRechargeRemainsUnresolved() {
        var classifier = new NarrationClassifier();
        assertEquals(BalanceEligibility.UNDETERMINED, classifier.classify(Direction.DEBIT,
                "Recharge for Customer to 150501OTHERHOME by - SYN").balanceEligibility());
    }
    @Test
    void loanPaymentsCreditIsBorrowedFundsFromUnidentifiedProvider() {
        var c = new NarrationClassifier().classify(Direction.CREDIT, "Loan Payments to - 254727***372 SYN");
        assertEquals("LOAN_DISBURSEMENT", c.transactionType());
        assertEquals("BORROWED_FUNDS", c.economicCategory());
        assertEquals(BalanceEligibility.INELIGIBLE, c.balanceEligibility());
        assertEquals("Unidentified provider", c.loanProvider());
        assertEquals(BalanceEligibility.UNDETERMINED,
                new NarrationClassifier().classify(Direction.DEBIT, "Loan Payments to - 254727***372 SYN").balanceEligibility());
    }
    @Test
    void hustlerFundDisbursementAndRepaymentAreClassifiedAsLoans() {
        var classifier = new NarrationClassifier();
        var disbursement = classifier.classify(Direction.CREDIT, "Term Loan Disbursement for H- Fund");
        assertEquals("LOAN_DISBURSEMENT", disbursement.transactionType());
        assertEquals("BORROWED_FUNDS", disbursement.economicCategory());
        assertEquals(BalanceEligibility.INELIGIBLE, disbursement.balanceEligibility());
        assertEquals("Hustler Fund", disbursement.loanProvider());
        for (String narration : new String[]{"Term Loan Repayment for H- Fund", "Term Loan Repayment for H- Fund with OD to 4000040 - HUSTLER FUND"}) {
            var repayment = classifier.classify(Direction.DEBIT, narration);
            assertEquals("LOAN_REPAYMENT", repayment.transactionType());
            assertEquals("DEBT_REPAYMENT", repayment.economicCategory());
            assertEquals(BalanceEligibility.ELIGIBLE, repayment.balanceEligibility());
            assertEquals("Hustler Fund", repayment.loanProvider());
        }
    }
    @Test
    void safaricomDataRechargeRecordsFulizaFundingOnlyWhenPresent() {
        var classifier = new NarrationClassifier();
        for (String funding : new String[]{" with Fuliza", ""}) {
            var c = classifier.classify(Direction.DEBIT, "Recharge for Customer" + funding
                    + " to 4093441SAFARICOM DATA BUNDLES by - SYN");
            assertEquals("MOBILE_DATA_PURCHASE", c.transactionType());
            assertEquals("TELECOM_EXPENSE", c.economicCategory());
            assertEquals("Spending", c.mainCategory());
            assertEquals("Mobile data and bundles", c.subCategory());
            assertEquals(BalanceEligibility.ELIGIBLE, c.balanceEligibility());
            assertEquals(funding.isEmpty() ? null : "FULIZA", c.fundingSource());
        }
        assertEquals(BalanceEligibility.UNDETERMINED,
                classifier.classify(Direction.DEBIT, "Recharge for Customer to another service").balanceEligibility());
    }
    @ParameterizedTest
    @CsvSource(delimiter='|',value={
        "8314985|Food", "7452695|Airtime", "7083054|Health", "888880|Energy", "573068|Supermarket",
        "809888|Travel", "222222|Government", "308900|Ticketing", "884621|Fuel", "7305816|Entertainment",
        "5486348|Church", "590555|Gambling", "4623230|Online business", "913350|Water",
        "7092021|Stationery / books", "7839177|Beauty", "4187807|Education"
    })
    void suppliedMerchantSubcategoriesHaveStablePurposeAndFunding(String payee,String sub) {
        var c=new NarrationClassifier().classify(Direction.DEBIT,"Merchant Payment Fuliza M-Pesa Online to "+payee+" - SYN");
        assertEquals("Spending",c.mainCategory());assertEquals(sub,c.subCategory());assertEquals("FULIZA",c.fundingSource());
        assertEquals(BalanceEligibility.ELIGIBLE,c.balanceEligibility());
    }
    @ParameterizedTest
    @CsvSource(delimiter='|',value={
        "SYN RESTAURANT|Food", "SYN CHEMIST|Health", "SYN PETROLEUM|Fuel", "SYN SUPERMARKET|Supermarket",
        "SYN LOUNGE|Entertainment", "SYN CHURCH|Church", "SPORTYBET SYN|Gambling", "SYN UNIVERSITY|Education",
        "SYN WATER|Water", "SYN TOURS AND TRAVELS|Travel", "SYN AIRTIME|Airtime", "KPLC SYN|Energy",
        "SYN COSMETICS|Beauty", "SYN BOOKSHOP|Stationery / books"
    })
    void purposeSuggestionsDoNotBlockSpendingWhenPayeeIsNotInExampleList(String name,String sub) {
        var c=new NarrationClassifier().classify(Direction.DEBIT,"Merchant Payment to 1234567 - "+name);
        assertEquals(sub,c.subCategory());assertEquals(BalanceEligibility.ELIGIBLE,c.balanceEligibility());
        assertTrue(c.explanation().startsWith("Suggested"));
    }
    @Test void fullPdfReturnsIncomeFormulaAndMutuallyExclusiveCategoryTotals() throws Exception {
        try(var pdf=getClass().getResourceAsStream("/fixtures/included-receipts.pdf");
                var expected=getClass().getResourceAsStream("/fixtures/included-receipts.expected.json")) {
            assertNotNull(pdf);assertNotNull(expected);
            var result=new DefaultStatementAnalyzer().analyze(new AnalysisInput(pdf.readAllBytes(),null,"MPESA","new-policy"));
            assertEquals(Status.COMPLETE,result.status());assertEquals("narration-v14",result.versions().classificationVersion());
            assertEquals("balance-v16",result.versions().metricPolicyVersion());
            assertEquals(new String(expected.readAllBytes(),StandardCharsets.UTF_8).strip(),AnalysisSmokeRunner.metricsProjection(result));
            var calculation=result.monthlyBreakdown().getFirst().incomeCalculation();
            assertEquals(0,new BigDecimal("9000.00").compareTo(calculation.includedReceipts()));
            assertEquals(0,new BigDecimal("300.00").compareTo(calculation.loanRepayments()));
            assertEquals(0,new BigDecimal("400.00").compareTo(calculation.spending()));
            assertEquals(0,new BigDecimal("8300.00").compareTo(calculation.monthlySurplus()));
            assertEquals(20,calculation.categoryBreakdown().stream().mapToInt(CategoryAmount::transactionCount).sum());
            assertEquals(9,calculation.categoryBreakdown().stream().filter(c->c.role()==CalculationRole.INFLOW).count());
            assertEquals(1,calculation.categoryBreakdown().stream().filter(c->c.subCategory().equals("Repayment - Sun King")&&c.role()==CalculationRole.DEBT_PAYMENT).count());
            assertEquals(0,calculation.categoryBreakdown().stream().filter(c->c.subCategory().equals("Energy")).count());
            assertTrue(calculation.formula().contains("Included receipts - Loan repayments - Spending"));
        }
    }
}
