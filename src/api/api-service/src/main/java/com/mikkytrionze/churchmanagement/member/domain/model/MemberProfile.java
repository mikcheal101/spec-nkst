package com.mikkytrionze.churchmanagement.member.domain.model;

import com.mikkytrionze.churchmanagement.shared.domain.Auditable;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.SQLRestriction;

import java.time.LocalDate;

@Getter
@Setter
@Entity
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "member_profiles")
@SuperBuilder(toBuilder = true)
@SQLRestriction("deleted = false")
public class MemberProfile extends Auditable {

    public enum BaptismStatus {
        BAPTIZED,
        NOT_BAPTIZED
    }

    public enum CommunicantStatus {
        COMMUNICANT,
        NOT_COMMUNICANT
    }

    @Column(name = "member_id", nullable = false, unique = true)
    private Long memberId;

    @Column(name = "church_id", nullable = false)
    private Long churchId;

    // Draft-nullable; submit-required enforced in service (FR-111 through FR-116).
    @Column(name = "display_name", length = 255)
    private String displayName;

    @Column(name = "street", length = 255)
    private String street;

    @Column(name = "city", length = 128)
    private String city;

    @Column(name = "state_or_region", length = 128)
    private String stateOrRegion;

    @Column(name = "country", length = 128)
    private String country;

    @Column(name = "postal_code", length = 32)
    private String postalCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "baptism_status", length = 16)
    private BaptismStatus baptismStatus;

    @Column(name = "baptism_date")
    private LocalDate baptismDate;

    @Column(name = "baptism_place", length = 255)
    private String baptismPlace;

    @Enumerated(EnumType.STRING)
    @Column(name = "communicant_status", length = 16)
    private CommunicantStatus communicantStatus;

    @Column(name = "communicant_date")
    private LocalDate communicantDate;

    @Column(name = "communicant_place", length = 255)
    private String communicantPlace;

    @Column(name = "photo_asset_id")
    private Long photoAssetId;

    @Column(name = "completion_flag", nullable = false)
    @Builder.Default
    private boolean completionFlag = false;

    @Column(name = "correction_notes", columnDefinition = "TEXT")
    private String correctionNotes;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 128)
    private String idempotencyKey;
}
