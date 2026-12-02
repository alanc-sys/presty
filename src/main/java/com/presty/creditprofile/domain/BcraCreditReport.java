package com.presty.creditprofile.domain;

import com.presty.creditprofile.BcraFetchStatus;
import com.presty.creditprofile.BcraReportView;
import com.presty.shared.money.MoneyUtils;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "bcra_credit_reports")
public class BcraCreditReport {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "cuit_cuil", length = 20, nullable = false, updatable = false)
    private String cuitCuil;

    @Column(name = "worst_situation")
    private Integer worstSituation;

    @Column(name = "total_debt_thousands", precision = 18, scale = 4)
    private BigDecimal totalDebtThousands;

    @Column(name = "bounced_checks_count", nullable = false)
    private int bouncedChecksCount;

    @Column(name = "entities_count", nullable = false)
    private int entitiesCount;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "raw_payload_json", columnDefinition = "jsonb")
    private String rawPayloadJson;

    @Enumerated(EnumType.STRING)
    @Column(name = "fetch_status", length = 20, nullable = false)
    private BcraFetchStatus fetchStatus;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "fetched_at", nullable = false, updatable = false)
    private Instant fetchedAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    protected BcraCreditReport() {
    }

    public BcraCreditReport(
            UUID id,
            UUID userId,
            String cuitCuil,
            Integer worstSituation,
            BigDecimal totalDebtThousands,
            int bouncedChecksCount,
            int entitiesCount,
            String rawPayloadJson,
            BcraFetchStatus fetchStatus,
            String errorMessage,
            Instant fetchedAt,
            Instant expiresAt
    ) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.userId = Objects.requireNonNull(userId, "userId must not be null");
        this.cuitCuil = Objects.requireNonNull(cuitCuil, "cuitCuil must not be null");
        this.worstSituation = worstSituation;
        this.totalDebtThousands = totalDebtThousands == null ? null : MoneyUtils.scaleMoney(totalDebtThousands);
        this.bouncedChecksCount = Math.max(0, bouncedChecksCount);
        this.entitiesCount = Math.max(0, entitiesCount);
        this.rawPayloadJson = rawPayloadJson;
        this.fetchStatus = Objects.requireNonNull(fetchStatus, "fetchStatus must not be null");
        this.errorMessage = errorMessage;
        this.fetchedAt = Objects.requireNonNull(fetchedAt, "fetchedAt must not be null");
        this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt must not be null");
    }

    public boolean isFreshAt(Instant now) {
        return expiresAt.isAfter(now);
    }

    public BcraReportView toView(boolean cached) {
        return new BcraReportView(
                id,
                cuitCuil,
                worstSituation,
                totalDebtThousands == null ? null : MoneyUtils.scaleMoney(totalDebtThousands),
                bouncedChecksCount,
                entitiesCount,
                fetchStatus,
                errorMessage,
                cached,
                fetchedAt,
                expiresAt
        );
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getCuitCuil() {
        return cuitCuil;
    }

    public BcraFetchStatus getFetchStatus() {
        return fetchStatus;
    }

    public Instant getFetchedAt() {
        return fetchedAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }
}
