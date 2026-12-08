package com.mikkytrionze.churchmanagement.profile.application.service;

import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.profile.api.request.ProfileRequest;
import com.mikkytrionze.churchmanagement.profile.api.response.ProfileResponse;
import com.mikkytrionze.churchmanagement.profile.domain.service.ProfileService;
import com.mikkytrionze.churchmanagement.shared.exception.ConflictException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProfileServiceImpl implements ProfileService {

    private final SecurityUtils securityUtils;
    private final MemberRepository memberRepository;
    private final PhoneNumberNormalizer phoneNumberNormalizer;
    private final JdbcTemplate jdbcTemplate;

    @Override
    @Transactional(readOnly = true)
    public ProfileResponse getProfile() {
        Member authenticatedMember = securityUtils.getLoggedInUser();
        return toResponse(authenticatedMember);
    }

    /**
     * T118 (019-member-mobile-onboarding, FR-121): contact changes go through the global
     * canonical pre-check before any mutation.
     *
     * <p>Phones are compared in digit canonical form (formatting only is ignored, mirroring
     * {@code MemberProfileService}); emails are compared trim plus lower-case. A duplicate
     * anywhere raises the exact signal {@code 409 PHONE_CONFLICT}/{@code 409 EMAIL_CONFLICT}
     * with an "already exists" message naming the conflicting contact, matching the
     * onboarding vocabulary. The legacy generic {@code PROFILE_CONTACT_CONFLICT} is no longer
     * raised here. The database uniques on {@code canonical_tel}/{@code canonical_email}
     * arbitrate the residual pre-check race; the catch below attributes the loser without
     * re-querying through the failed persistence context first (constraint text is
     * authoritative), falling back to a canonical re-check and finally rethrowing so the
     * shared handler keeps its generic 409 mapping.
     *
     * <p>T135 product decision (FR-117/FR-121): the pre-check and the attribution
     * fallback are deleted-inclusive JDBC lookups ({@link #canonicalTakenByAnother}),
     * mirroring {@code MemberProfileService#canonicalTakenByAnother}. The database
     * uniques cover every row including soft-deleted ones — MySQL/MariaDB, the
     * production target, have no partial unique index — so contact identity is
     * never recycled: a phone/email held by a soft-deleted row conflicts here
     * with the exact signal from the pre-check instead of passing the check and
     * failing at flush. Deleting a member therefore intentionally does NOT clear
     * its canonical columns; re-registration must use a new contact. The
     * derived {@code existsByCanonical*AndIdNot} repository checks are not used
     * here because they inherit the {@code deleted = false} entity restriction
     * and would miss deleted-held contacts.
     *
     * <p>T152 (019-member-mobile-onboarding, FR-121): the shared
     * {@code GlobalExceptionHandler} renders {@code ConflictException} via
     * {@code conflictDetails}, carrying {@code details.conflictingField}
     * ({@code PHONE_CONFLICT}/{@code PHONE_ALREADY_EXISTS} to {@code phone},
     * {@code EMAIL_CONFLICT}/{@code EMAIL_ALREADY_EXISTS} to {@code email}) so
     * {@code /api/v1/profile} 409s expose the explicit field key from the
     * profile contract without clients parsing message text. This service
     * emits the field-naming codes and messages that mapping keys off.
     */
    @Override
    @Transactional
    public ProfileResponse updateProfile(ProfileRequest request) {
        Member existingMember = securityUtils.getLoggedInUser();
        Long memberId = existingMember.getId();

        String firstName = trimToNull(request.getFirstName());
        String lastName = trimToNull(request.getLastName());
        String middleName = trimToNull(request.getMiddleName());
        String tel = trimToNull(request.getTel());
        String email = trimToNull(request.getEmailAddress());

        String canonicalTel = tel == null ? null : canonicalPhone(tel);
        String canonicalEmail = email == null ? null : canonicalEmail(email);

        if (canonicalTel != null
                && canonicalTakenByAnother("canonical_tel", canonicalTel, memberId)) {
            throw new ConflictException("PHONE_CONFLICT", "phone already exists");
        }
        if (canonicalEmail != null
                && canonicalTakenByAnother("canonical_email", canonicalEmail, memberId)) {
            throw new ConflictException("EMAIL_CONFLICT", "email already exists");
        }

        // Partial-safe/no-clobber: only supported editable fields are mutated.
        if (firstName != null) existingMember.setFirstName(firstName);
        if (lastName != null) existingMember.setLastName(lastName);
        if (request.getMiddleName() != null) existingMember.setMiddleName(middleName);
        if (request.getEmailAddress() != null) existingMember.setEmailAddress(canonicalEmail);
        if (tel != null) existingMember.setTel(canonicalTel);

        final Member updatedMember;
        try {
            updatedMember = memberRepository.saveAndFlush(existingMember);
        } catch (DataIntegrityViolationException duplicate) {
            log.warn("Profile contact race for member {}", memberId);
            throw attributeConflict(memberId, duplicate, canonicalTel, canonicalEmail);
        }
        return toResponse(updatedMember);
    }

    private ProfileResponse toResponse(Member member) {
        String tel = trimToNull(member.getTel());
        String email = trimToNull(member.getEmailAddress());
        return ProfileResponse.builder()
                .firstName(trimToNull(member.getFirstName()))
                .middleName(trimToNull(member.getMiddleName()))
                .lastName(trimToNull(member.getLastName()))
                .email(email)
                .phoneNumber(tel)
                .username(tel != null ? tel : email)
                .build();
    }

    private String canonicalPhone(String raw) {
        return phoneNumberNormalizer.normalize(raw);
    }

    private static String canonicalEmail(String raw) {
        return raw.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * T135 (FR-121): deleted-inclusive canonical lookup excluding the caller's
     * own row, mirroring {@code MemberProfileService#canonicalTakenByAnother}.
     * A fixed column name from the two constants above is interpolated (never
     * client input). The lookup intentionally covers soft-deleted rows (no
     * {@code deleted} predicate): the database uniques cover all rows too, and
     * the T135 product decision keeps it that way (contact identity is never
     * recycled), so the pre-check and the constraint agree instead of the check
     * passing and the flush failing. Derived repository checks cannot be used
     * here: they inherit the {@code deleted = false} entity restriction.
     */
    private boolean canonicalTakenByAnother(String column, String value, Long selfId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM members WHERE " + column + " = ? AND id <> ?",
                Integer.class, value, selfId);
        return count != null && count > 0;
    }

    /**
     * T118: attributes a write-path unique violation to the conflicting contact. The fired
     * constraint name is authoritative while the winner's commit may still be in flight;
     * only when the text names nothing does a canonical re-check run. Anything else
     * rethrows the original violation so the shared handler keeps its generic mapping.
     *
     * <p>T135: the re-check is the same deleted-inclusive JDBC lookup as the
     * pre-check, so a deleted-held contact attributes exactly instead of
     * escaping as generic {@code CONFLICT}. No JPA query runs here: the
     * persistence context just failed a flush and any auto-flush re-query would
     * re-fire the violation and escape as a shapeless generic 409.
     */
    private ConflictException attributeConflict(Long memberId, DataIntegrityViolationException duplicate,
            String canonicalTel, String canonicalEmail) {
        String hint = constraintHint(duplicate);
        if (hint == null) {
            try {
                if (canonicalTel != null
                        && canonicalTakenByAnother("canonical_tel", canonicalTel, memberId)) {
                    hint = "phone";
                } else if (canonicalEmail != null
                        && canonicalTakenByAnother("canonical_email", canonicalEmail, memberId)) {
                    hint = "email";
                }
            } catch (RuntimeException lookupFailed) {
                log.warn("Profile conflict attribution lookup failed for member {}", memberId,
                        lookupFailed);
            }
        }
        if ("phone".equals(hint)) {
            return new ConflictException("PHONE_CONFLICT", "phone already exists");
        }
        if ("email".equals(hint)) {
            return new ConflictException("EMAIL_CONFLICT", "email already exists");
        }
        return new ConflictException("CONFLICT", "Request conflicts with existing data");
    }

    /**
     * T118: reads the fired constraint name from the database error text. H2 reports the
     * named constraint/index, MySQL reports the key name; matching is case-insensitive and
     * canonical names are tested before the {@code tel} substring they contain.
     */
    private static String constraintHint(DataIntegrityViolationException duplicate) {
        Throwable specific = duplicate.getMostSpecificCause();
        String raw = (specific != null ? String.valueOf(specific.getMessage())
                : String.valueOf(duplicate.getMessage())).toLowerCase(Locale.ROOT);
        if (raw.contains("canonical_tel")) {
            return "phone";
        }
        if (raw.contains("canonical_email")) {
            return "email";
        }
        if (raw.contains("email_address")) {
            return "email";
        }
        if (raw.contains("members(tel") || raw.contains("members (tel")
                || raw.contains("`tel`") || raw.contains("'tel'")) {
            return "phone";
        }
        return null;
    }

    private static String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
