package com.presty;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Testcontainers
@ActiveProfiles("test")
class SchemaMigrationIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void flywayAppliesV1AndCreatesAllTwelveNormalizedTables() {
        List<String> tables = jdbcTemplate.queryForList(
                """
                SELECT table_name
                FROM information_schema.tables
                WHERE table_schema = 'public'
                  AND table_type = 'BASE TABLE'
                  AND table_name <> 'flyway_schema_history'
                """,
                String.class
        );

        assertThat(tables).containsExactlyInAnyOrder(
                "users",
                "lenders",
                "lender_settings",
                "lender_allowed_frequencies",
                "lender_borrowers",
                "loans",
                "installments",
                "payments",
                "payment_allocations",
                "ledger_entries",
                "late_fee_accruals",
                "idempotency_keys"
        );
    }

    @Test
    void databaseEnforcesCriticalFinancialAndIdempotencyConstraints() {
        UUID lenderUserId = UUID.randomUUID();
        UUID borrowerUserId = UUID.randomUUID();
        UUID lenderId = UUID.randomUUID();

        // Insert lender user (password_hash nullable for future OAuth2 support)
        jdbcTemplate.update(
                """
                INSERT INTO users (id, email, password_hash, role, status, full_name)
                VALUES (?, ?, NULL, 'LENDER', 'VERIFIED', 'Lender User')
                """,
                lenderUserId, "lender-" + lenderUserId + "@presty.test"
        );
        jdbcTemplate.update(
                """
                INSERT INTO users (id, email, password_hash, role, status, full_name, document_type, document_number)
                VALUES (?, ?, '$2a$10$hash', 'BORROWER', 'VERIFIED', 'Borrower User', 'DNI', ?)
                """,
                borrowerUserId, "borrower-" + borrowerUserId + "@presty.test", "DNI-" + borrowerUserId.toString().substring(0, 8)
        );
        jdbcTemplate.update(
                "INSERT INTO lenders (id, user_id, display_name) VALUES (?, ?, 'Presty Main')",
                lenderId, lenderUserId
        );
        jdbcTemplate.update(
                """
                INSERT INTO lender_settings (
                    lender_id, default_interest_type, default_monthly_interest_rate,
                    min_amount, max_amount, min_installments, max_installments,
                    default_grace_days, default_daily_late_fee_rate
                ) VALUES (?, 'FLAT_SIMPLE', 0.100000, 10000.0000, 500000.0000, 1, 12, 2, 0.010000)
                """,
                lenderId
        );

        // 1. lender_allowed_frequencies rejects invalid frequency values
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO lender_allowed_frequencies (lender_id, frequency) VALUES (?, 'YEARLY')",
                lenderId
        )).isInstanceOf(DataIntegrityViolationException.class);

        jdbcTemplate.update(
                "INSERT INTO lender_allowed_frequencies (lender_id, frequency) VALUES (?, 'MONTHLY')",
                lenderId
        );

        // 2. loans rejects non-positive principal_amount
        assertThatThrownBy(() -> jdbcTemplate.update(
                """
                INSERT INTO loans (
                    id, lender_id, borrower_user_id, principal_amount, interest_type,
                    monthly_interest_rate, effective_period_rate, frequency, installment_count,
                    grace_days, daily_late_fee_rate, total_interest_expected, total_amount_expected,
                    first_due_date, status, requested_by
                ) VALUES (?, ?, ?, 0.0000, 'FLAT_SIMPLE', 0.100000, 0.100000, 'MONTHLY', 3, 2, 0.010000,
                          0.0000, 0.0000, ?, 'PENDING_APPROVAL', ?)
                """,
                UUID.randomUUID(), lenderId, borrowerUserId, LocalDate.of(2026, 12, 15), borrowerUserId
        )).isInstanceOf(DataIntegrityViolationException.class);

        // Insert valid loan + installment + ledger entry to test installment bounds and accrual idempotency
        UUID loanId = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO loans (
                    id, lender_id, borrower_user_id, principal_amount, interest_type,
                    monthly_interest_rate, effective_period_rate, frequency, installment_count,
                    grace_days, daily_late_fee_rate, total_interest_expected, total_amount_expected,
                    first_due_date, status, requested_by
                ) VALUES (?, ?, ?, 100000.0000, 'FLAT_SIMPLE', 0.100000, 0.100000, 'MONTHLY', 2, 2, 0.010000,
                          20000.0000, 120000.0000, ?, 'ACTIVE', ?)
                """,
                loanId, lenderId, borrowerUserId, LocalDate.of(2026, 12, 15), borrowerUserId
        );

        UUID installmentId = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO installments (
                    id, loan_id, installment_number, due_date, principal_due, interest_due, late_fee_due
                ) VALUES (?, ?, 1, ?, 50000.0000, 10000.0000, 1000.0000)
                """,
                installmentId, loanId, LocalDate.of(2026, 12, 15)
        );

        // 3. installments rejects late_fee_paid + late_fee_waived > late_fee_due
        assertThatThrownBy(() -> jdbcTemplate.update(
                "UPDATE installments SET late_fee_paid = 600.0000, late_fee_waived = 500.0000 WHERE id = ?",
                installmentId
        )).isInstanceOf(DataIntegrityViolationException.class);

        // 4. ledger_entries rejects amount = 0
        assertThatThrownBy(() -> jdbcTemplate.update(
                """
                INSERT INTO ledger_entries (id, loan_id, entry_type, amount, balance_after)
                VALUES (?, ?, 'LATE_FEE_ACCRUED', 0.0000, 120000.0000)
                """,
                UUID.randomUUID(), loanId
        )).isInstanceOf(DataIntegrityViolationException.class);

        UUID ledgerEntryId = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO ledger_entries (id, loan_id, installment_id, entry_type, amount, balance_after)
                VALUES (?, ?, ?, 'LATE_FEE_ACCRUED', 600.0000, 120600.0000)
                """,
                ledgerEntryId, loanId, installmentId
        );

        // 5. late_fee_accruals enforces UNIQUE (installment_id, accrual_date)
        LocalDate accrualDate = LocalDate.of(2026, 12, 18);
        jdbcTemplate.update(
                """
                INSERT INTO late_fee_accruals (
                    id, loan_id, installment_id, accrual_date, base_overdue_amount,
                    daily_rate, accrued_amount, ledger_entry_id
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """,
                UUID.randomUUID(), loanId, installmentId, accrualDate,
                new BigDecimal("60000.0000"), new BigDecimal("0.010000"), new BigDecimal("600.0000"), ledgerEntryId
        );

        assertThatThrownBy(() -> jdbcTemplate.update(
                """
                INSERT INTO late_fee_accruals (
                    id, loan_id, installment_id, accrual_date, base_overdue_amount,
                    daily_rate, accrued_amount, ledger_entry_id
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """,
                UUID.randomUUID(), loanId, installmentId, accrualDate,
                new BigDecimal("60000.0000"), new BigDecimal("0.010000"), new BigDecimal("600.0000"), ledgerEntryId
        )).isInstanceOf(DataIntegrityViolationException.class);
    }
}
