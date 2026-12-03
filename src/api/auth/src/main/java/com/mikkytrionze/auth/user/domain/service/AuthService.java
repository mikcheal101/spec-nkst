package com.mikkytrionze.auth.user.domain.service;

import com.mikkytrionze.auth.user.api.request.SignInRequest;
import com.mikkytrionze.auth.user.api.request.SignOutRequest;
import com.mikkytrionze.auth.user.api.response.SignInResponse;

/**
 * Service interface for handling authentication and user identity workflows.
 * Manages session authentication and logout. Public self-registration is retired;
 * accounts are created only by an authorized administrator.
 */
public interface AuthService {

    /**
     * Validates user credentials and generates an authentication token and refresh token.
     *
     * @param signInRequest The DTO containing username and password.
     * @return A {@link SignInResponse} containing the access and refresh tokens.
     */
    SignInResponse authenticateUser(SignInRequest signInRequest);

    /**
     * Invalidates the current user session and clears authentication tokens.
     *
     * @param signOutRequest The DTO containing the token or session identifier to be revoked.
     * @return true if the logout operation completed successfully, false otherwise.
     */
    Boolean logOutUser(SignOutRequest signOutRequest);
}
