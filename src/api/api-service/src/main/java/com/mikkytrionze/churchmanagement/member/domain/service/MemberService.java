package com.mikkytrionze.churchmanagement.member.domain.service;

import com.mikkytrionze.churchmanagement.member.api.request.MemberRequest;
import com.mikkytrionze.role.application.dto.UserUpdatedEvent;
import com.mikkytrionze.churchmanagement.member.api.request.UpdateMemberRequest;
import com.mikkytrionze.churchmanagement.member.api.response.MemberResponse;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.BaptismRecord;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * Service interface for Member domain operations.
 * Handles lifecycle, retrieval, and business logic for Member entities.
 */
public interface MemberService {

    /**
     * Performs a soft-delete of the member identified by ID.
     *
     * @param id The unique identifier of the member to be removed.
     */
    void deleteMember(final Long id);

    /**
     * Retrieves the details of a specific member.
     *
     * @param id The unique identifier of the member.
     * @return The {@link MemberResponse} matching the requested ID.
     */
    MemberResponse getById(final Long id);

    /**
     * Retrieves the details of a specific member.
     *
     * @param id The unique identifier of the member.
     * @return The {@link Member} matching the requested ID.
     */
    Member findMemberById(final Long id);

    /**
     * Persists a new member record in the system.
     *
     * @param memberRequest The MemberRequest entity to be saved.
     * @return The saved {@link MemberResponse} including the generated ID.
     */
    com.mikkytrionze.churchmanagement.member.api.response.MemberCreateResponse saveMember(MemberRequest memberRequest);

    /**
     * Creates a Guest invite. Only a church admin or clerk of the church may call.
     * There is no public registration. The new Guest starts at tier GUEST, version 0.
     *
     * @param churchId the church receiving the Guest (required, server-scoped)
     * @param displayName the invited display name (required)
     * @return the created Guest including the generated ID
     */
    com.mikkytrionze.churchmanagement.member.api.response.MemberCreateResponse createGuest(
            Long churchId, String tel, String firstName, String lastName);

    com.mikkytrionze.churchmanagement.member.api.response.CredentialStatusResponse retryCredential(Long memberId);

    /**
     * Updates information for an existing member.
     *
     * @param id The unique identifier of the member to update.
     * @param member The Member entity containing the updated details.
     * @return The updated {@link MemberResponse}.
     */
    MemberResponse updateMember(final Long id, UpdateMemberRequest member);

    /**
     * Retrieves a paginated view of all the members.
     *
     * @param pageable Pagination and sorting info.
     * @return A {@link Page} of {@link MemberResponse} objects.
     */
    Page<MemberResponse> getAllMembers(Pageable pageable);

    /**
     * Retrieves a paginated view of members visible to the current principal, optionally
     * filtered by baptism state (true = baptised, false = non-baptised, null = all).
     */
    Page<MemberResponse> getAllMembers(Pageable pageable, Boolean baptised);

    /**
     * Retrieves a paginated view of members from a church.
     *
     * @param churchId The unique identifier of the church to fetch from.
     * @param pageable Pagination and sorting info.
     * @return A {@link Page} of {@link MemberResponse} objects.
     */
    Page<MemberResponse> getAllChurchMembers(final Long churchId, Pageable pageable);

    /** Church-scoped variant with an explicit baptism-state filter. */
    Page<MemberResponse> getAllChurchMembers(final Long churchId, Pageable pageable, Boolean baptised);

    /**
     * Retrieves a details of a specific church
     * @param churchId The church unique identifier.
     * @param memberId The member unique identifier.
     * @return The {@link MemberResponse} matching the requested ids.
     */
    MemberResponse getChurchMember(final Long churchId, final Long memberId);

    /**
     * Fetches all the members that are prospective church admins.
     * @param churchId - The church which requires the admin.
     * @param pageable Pagination.
     * @return The {@link Page} of {@link MemberResponse}.
     */
    Page<MemberResponse> fetchProspectiveAdmins(final Long churchId, Pageable pageable);

    /**
     * Processes an event triggered when a user's information has been updated
     * in the identity or authentication system, ensuring the local member record
     * is synchronized with these changes.
     *
     * @param userUpdatedEvent the event object containing the updated user information
     */
    void processUserUpdatedEvent(UserUpdatedEvent userUpdatedEvent);

    /**
     * Searches for members based on a provided query string (e.g., name or contact details)
     * and returns a paginated list of matching records.
     *
     * @param query    the search term to match against member attributes
     * @param pageable pagination and sorting information
     * @return a {@link Page} of {@link MemberResponse} objects matching the search criteria
     */
    Page<MemberResponse> searchMembers(String query, Pageable pageable);

    /** Church-scoped search with an explicit baptism-state filter. */
    Page<MemberResponse> searchMembers(String query, Pageable pageable, Boolean baptised);

    /** Read-only directory projection for a member-record holder, gated by the caller's scope. */
    com.mikkytrionze.churchmanagement.member.api.response.MemberDirectoryResponse getDirectory(Long id);

    /** Read-only directory projection for an account with no member row, resolved by affiliation. */
    com.mikkytrionze.churchmanagement.member.api.response.AccountDirectoryResponse getDirectoryByUser(Long userId);
}
