package com.mikkytrionze.churchmanagement.member.domain.model;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.shared.domain.Auditable;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.SQLRestriction;

import java.util.Objects;
import java.util.Set;

/**
 * T041 (019-member-mobile-onboarding): passport-photo media record.
 *
 * <p>Each asset belongs to exactly one {@link Member} and exactly one {@link Church}
 * (tenant scope, FR-108). The primary key is the inherited {@code id} (data-model
 * {@code assetId}); tenant lookups use the composite key
 * {@code (churchId, ownerMemberId, assetId)} backed by the
 * {@code idx_member_media_church_owner} migration index. Ownership is checked on
 * every read (FR-109) and every write (FR-110) via {@link #belongsTo(Long, Long)}.
 *
 * <p>Only {@code passport_photo} assets exist in this feature (data-model MediaAsset).
 * Accepted file types are JPG, JPEG, PNG and WEBP (FR-105); sizes are bounded to
 * 10&nbsp;KB minimum (FR-107) and 5&nbsp;MB maximum (FR-106).
 */
@Getter
@Setter
@Entity
@NoArgsConstructor
@AllArgsConstructor
@Table(
        name = "member_media_assets",
        indexes = {
            @Index(name = "idx_member_media_church_owner",
                    columnList = "church_id, owner_member_id"),
            @Index(name = "idx_member_media_owner_state",
                    columnList = "owner_member_id, upload_state")
        }
)
@SuperBuilder(toBuilder = true)
@SQLRestriction("deleted = false")
public class MediaAsset extends Auditable {

    /** Minimum accepted file size: 10 KB (FR-107). */
    public static final int MIN_FILE_SIZE_BYTES = 10 * 1024;

    /** Maximum accepted file size: 5 MB (FR-106). */
    public static final int MAX_FILE_SIZE_BYTES = 5 * 1024 * 1024;

    /** Accepted file types (FR-105). */
    public static final Set<String> ACCEPTED_FILE_TYPES = Set.of("JPG", "JPEG", "PNG", "WEBP");

    /** Asset type; only passport photos exist in this feature. */
    public enum AssetType {
        PASSPORT_PHOTO
    }

    /** Accepted upload file types (FR-105). */
    public enum FileType {
        JPG,
        JPEG,
        PNG,
        WEBP
    }

    /** Upload lifecycle: {@code STAGED} means uploaded but not attached to a profile. */
    public enum UploadState {
        STAGED,
        ATTACHED
    }

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_member_id", nullable = false)
    private Member ownerMember;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "church_id", nullable = false)
    private Church church;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "asset_type", nullable = false, length = 32)
    @Builder.Default
    private AssetType assetType = AssetType.PASSPORT_PHOTO;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "file_type", nullable = false, length = 8)
    private FileType fileType;

    @NotNull
    @Min(MIN_FILE_SIZE_BYTES)
    @Max(MAX_FILE_SIZE_BYTES)
    @Column(name = "file_size_bytes", nullable = false)
    private Integer fileSizeBytes;

    @NotBlank
    @Column(name = "storage_reference", nullable = false)
    private String storageReference;

    @Column(name = "consent_flag", nullable = false)
    @Builder.Default
    private boolean consentFlag = false;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "upload_state", nullable = false, length = 16)
    @Builder.Default
    private UploadState uploadState = UploadState.STAGED;

    /**
     * Tenant plus ownership predicate for FR-109/FR-110: true only when this asset
     * lives in {@code churchId} and is owned by {@code ownerMemberId}.
     */
    public boolean belongsTo(Long churchId, Long ownerMemberId) {
        if (churchId == null || ownerMemberId == null || church == null || ownerMember == null) {
            return false;
        }
        return Objects.equals(church.getId(), churchId)
                && Objects.equals(ownerMember.getId(), ownerMemberId);
    }

    /** Idempotent staged-to-attached transition used when a profile submit links the photo. */
    public void attach() {
        this.uploadState = UploadState.ATTACHED;
    }

    public boolean isAttached() {
        return uploadState == UploadState.ATTACHED;
    }

    @PrePersist
    @PreUpdate
    void validateInvariants() {
        if (ownerMember == null) {
            throw new IllegalStateException("MediaAsset requires an owner member");
        }
        if (church == null) {
            throw new IllegalStateException("MediaAsset requires a church tenant");
        }
        if (fileType == null) {
            throw new IllegalStateException("MediaAsset requires a file type");
        }
        if (fileSizeBytes == null
                || fileSizeBytes < MIN_FILE_SIZE_BYTES
                || fileSizeBytes > MAX_FILE_SIZE_BYTES) {
            throw new IllegalStateException(
                    "MediaAsset file size must be between 10 KB and 5 MB");
        }
        if (storageReference == null || storageReference.isBlank()) {
            throw new IllegalStateException("MediaAsset requires a storage reference");
        }
    }
}
