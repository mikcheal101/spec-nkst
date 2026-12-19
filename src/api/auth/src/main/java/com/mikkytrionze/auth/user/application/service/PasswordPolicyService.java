package com.mikkytrionze.auth.user.application.service;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The authoritative password composition policy from
 * {@code specs/011-member-onboarding-hardening/data-model.md} §4.
 *
 * <p>Every check is additive: {@link #validate} reports all violations together in a stable
 * order so the UI can render field-level messages without a round trip per rule.</p>
 */
@Service
public class PasswordPolicyService {

    public static final int MIN_LENGTH = 12;

    private static final String UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String LOWER = "abcdefghijkmnopqrstuvwxyz";
    private static final String DIGITS = "23456789";
    private static final String SYMBOLS = "!@#$%^&*()-_=+[]{};:'\",.<>/?\\|~`";
    private static final String ALL = UPPER + LOWER + DIGITS + SYMBOLS;
    private static final int GENERATED_LENGTH = 20;
    private static final int MAX_GENERATION_ATTEMPTS = 256;

    private static final Set<String> COMMON_PASSWORDS = loadCommonPasswords();

    private final SecureRandom random = new SecureRandom();

    public record PasswordIdentity(String username, String phoneNumber, String email, String fullName) {
    }

    public List<String> validate(String newPassword, String confirmation, String currentPassword,
                                 PasswordIdentity identity) {
        List<String> violations = new ArrayList<>();
        String candidate = newPassword == null ? "" : newPassword;
        String normalized = candidate.toLowerCase(Locale.ROOT);

        addCompositionViolations(violations, candidate);
        if (COMMON_PASSWORDS.contains(normalized)) {
            violations.add("COMMON_PASSWORD");
        }
        if (currentPassword != null && !currentPassword.isEmpty() && candidate.equals(currentPassword)) {
            violations.add("SAME_AS_CURRENT");
        }
        if (containsIdentity(candidate, identity)) {
            violations.add("CONTAINS_IDENTITY");
        }
        if (confirmation != null && !confirmation.equals(candidate)) {
            violations.add("MISMATCH");
        }
        return Collections.unmodifiableList(violations);
    }

    private static void addCompositionViolations(List<String> violations, String candidate) {
        if (candidate.codePointCount(0, candidate.length()) < MIN_LENGTH) {
            violations.add("TOO_SHORT");
        }
        if (candidate.codePoints().noneMatch(Character::isUpperCase)) {
            violations.add("MISSING_UPPER");
        }
        if (candidate.codePoints().noneMatch(Character::isLowerCase)) {
            violations.add("MISSING_LOWER");
        }
        if (candidate.codePoints().noneMatch(Character::isDigit)) {
            violations.add("MISSING_NUMBER");
        }
        if (candidate.codePoints().noneMatch(cp -> SYMBOLS.indexOf(cp) >= 0)) {
            violations.add("MISSING_SYMBOL");
        }
    }

    public String generateTemporaryPassword(PasswordIdentity identity) {
        for (int attempt = 0; attempt < MAX_GENERATION_ATTEMPTS; attempt++) {
            String candidate = randomCandidate();
            if (validate(candidate, candidate, null, identity).isEmpty()) {
                return candidate;
            }
        }
        throw new IllegalStateException("Unable to generate a policy-compliant temporary password");
    }

    private String randomCandidate() {
        StringBuilder builder = new StringBuilder(GENERATED_LENGTH);
        builder.append(pick(UPPER));
        builder.append(pick(LOWER));
        builder.append(pick(DIGITS));
        builder.append(pick(SYMBOLS));
        for (int i = 4; i < GENERATED_LENGTH; i++) {
            builder.append(pick(ALL));
        }
        List<Character> chars = new ArrayList<>(builder.length());
        for (int i = 0; i < builder.length(); i++) {
            chars.add(builder.charAt(i));
        }
        Collections.shuffle(chars, random);
        StringBuilder shuffled = new StringBuilder(chars.size());
        chars.forEach(shuffled::append);
        return shuffled.toString();
    }

    private char pick(String source) {
        return source.charAt(random.nextInt(source.length()));
    }

    private boolean containsIdentity(String candidate, PasswordIdentity identity) {
        if (identity == null) {
            return false;
        }
        String normalized = candidate.toLowerCase(Locale.ROOT);
        for (String source : identitySources(identity)) {
            if (source != null && source.length() >= 3 && normalized.contains(source)) {
                return true;
            }
        }
        return false;
    }

    private List<String> identitySources(PasswordIdentity identity) {
        List<String> sources = new ArrayList<>();
        addIdentity(sources, identity.username());
        addIdentity(sources, identity.phoneNumber());
        if (identity.email() != null) {
            addIdentity(sources, identity.email());
            int at = identity.email().indexOf('@');
            if (at > 0) {
                addIdentity(sources, identity.email().substring(0, at));
            }
        }
        if (identity.fullName() != null) {
            for (String token : identity.fullName().split("[^\\p{L}\\p{N}]+")) {
                addIdentity(sources, token);
            }
        }
        return sources;
    }

    private void addIdentity(List<String> sources, String value) {
        if (value != null && !value.isBlank()) {
            sources.add(value.toLowerCase(Locale.ROOT));
        }
    }

    private static Set<String> loadCommonPasswords() {
        Set<String> entries = new HashSet<>();
        ClassPathResource resource = new ClassPathResource("security/common-passwords.txt");
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(resource.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String value = line.strip().toLowerCase(Locale.ROOT);
                if (!value.isEmpty() && !value.startsWith("#")) {
                    entries.add(value);
                }
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Common-password denylist is required", ex);
        }
        if (entries.isEmpty()) {
            throw new IllegalStateException("Common-password denylist must not be empty");
        }
        return Set.copyOf(entries);
    }
}
