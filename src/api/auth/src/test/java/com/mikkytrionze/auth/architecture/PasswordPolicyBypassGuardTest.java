package com.mikkytrionze.auth.architecture;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * C1/T140. A source-scan guard (no new ArchUnit dependency) that fails when a caller-supplied
 * password is encoded outside the approved credential classes, or when public self-registration
 * is re-introduced.
 */
class PasswordPolicyBypassGuardTest {

    /** The only classes allowed to call {@code PasswordEncoder.encode(...)}. */
    private static final List<String> APPROVED_ENCODERS = List.of(
            "user/application/service/TemporaryCredentialService.java",
            "user/application/service/CredentialLifecycleService.java",
            "user/infrastructure/database/Seeder.java");

    @Test
    void onlyApprovedCredentialClassesEncodePasswords() throws IOException {
        Path mainSources = repositoryRoot().resolve("src/api/auth/src/main/java");
        try (Stream<Path> files = Files.walk(mainSources)) {
            List<String> offenders = files
                    .filter(path -> path.toString().endsWith(".java"))
                    .filter(PasswordPolicyBypassGuardTest::containsEncode)
                    .map(path -> mainSources.relativize(path).toString().replace('\\', '/'))
                    .filter(relative -> APPROVED_ENCODERS.stream().noneMatch(relative::endsWith))
                    .toList();
            assertTrue(offenders.isEmpty(),
                    () -> "PasswordEncoder.encode( must only appear in approved credential classes, "
                            + "but found: " + offenders);
        }
    }

    @Test
    void passwordSettingControllersDelegateToThePolicyBoundService() throws IOException {
        Path mainSources = repositoryRoot().resolve("src/api/auth/src/main/java");
        Path profileController = mainSources.resolve(
                "com/mikkytrionze/auth/user/api/ProfileSecurityController.java");
        String source = Files.readString(profileController);

        assertTrue(source.contains("credentialLifecycleService.changePassword("),
                "ProfileSecurityController must delegate to CredentialLifecycleService.changePassword");
        assertFalse(source.contains("PasswordEncoder.encode("),
                "ProfileSecurityController must not encode a caller-supplied password");
    }

    @Test
    void credentialLifecycleServiceValidatesBeforeEncoding() throws IOException {
        Path service = repositoryRoot().resolve(
                "src/api/auth/src/main/java/com/mikkytrionze/auth/user/application/service/CredentialLifecycleService.java");
        String source = Files.readString(service);
        int method = source.indexOf("public void changePassword(");
        assertTrue(method >= 0, "CredentialLifecycleService must expose changePassword");
        int validate = source.indexOf("passwordPolicyService.validate(", method);
        int encode = source.indexOf("passwordEncoder.encode(", method);
        assertTrue(validate > method, "changePassword must call PasswordPolicyService.validate");
        assertTrue(encode > validate,
                "policy validation must precede the password encode inside changePassword");
    }

    @Test
    void publicSelfRegistrationRouteIsAbsent() throws IOException {
        Path mainSources = repositoryRoot().resolve("src/api/auth/src/main/java");
        try (Stream<Path> files = Files.walk(mainSources)) {
            List<String> offenders = files
                    .filter(path -> path.toString().endsWith(".java"))
                    .filter(PasswordPolicyBypassGuardTest::containsSignUpMapping)
                    .map(Path::toString)
                    .toList();
            assertTrue(offenders.isEmpty(),
                    () -> "public self-registration must not be mapped: " + offenders);
        }
        assertFalse(Files.exists(mainSources.resolve(
                        "com/mikkytrionze/auth/user/api/request/SignupRequest.java")),
                "SignupRequest must be removed with public self-registration");
    }

    private static boolean containsEncode(Path path) {
        try {
            return Files.readString(path).contains("PasswordEncoder.encode(");
        } catch (IOException ex) {
            throw new IllegalStateException("Unable to read " + path, ex);
        }
    }

    private static boolean containsSignUpMapping(Path path) {
        try {
            String source = Files.readString(path);
            return source.contains("@PostMapping(\"/sign-up\")")
                    || source.contains("@PostMapping(value = \"/sign-up\"");
        } catch (IOException ex) {
            throw new IllegalStateException("Unable to read " + path, ex);
        }
    }

    private static Path repositoryRoot() {
        Path current = Paths.get(System.getProperty("user.dir")).toAbsolutePath();
        while (current != null) {
            if (Files.exists(current.resolve(".git")) || Files.exists(current.resolve(".specify"))) {
                return current;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("could not locate repository root");
    }
}
