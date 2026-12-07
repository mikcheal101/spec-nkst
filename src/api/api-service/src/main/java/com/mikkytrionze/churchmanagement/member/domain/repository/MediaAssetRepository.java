package com.mikkytrionze.churchmanagement.member.domain.repository;

import com.mikkytrionze.churchmanagement.member.domain.model.MediaAsset;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * T044 (019-member-mobile-onboarding): persistence for P3 passport-photo assets.
 *
 * <p>The T041 entity models the tenant key {@code (churchId, ownerMemberId, assetId)}
 * but no repository landed with it; the T043 media service is stateless validation
 * only. This repository is the durable system of record the P3 controller persists
 * staged assets through (the numeric primary key is the contract {@code photoId}).
 */
@Repository
public interface MediaAssetRepository extends JpaRepository<MediaAsset, Long> {
}
