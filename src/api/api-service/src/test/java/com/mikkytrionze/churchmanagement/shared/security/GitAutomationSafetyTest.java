package com.mikkytrionze.churchmanagement.shared.security;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Constitution X guard: repository/Git automation must be opt-in, must never
 * stage the whole worktree or fetch by default, and must only delete hook-owned
 * temporary message files.
 */
class GitAutomationSafetyTest {

  private static final List<Pattern> WHOLE_TREE_ADD_PATTERNS = List.of(
      Pattern.compile("git\\s+add\\s+\\.\\s*(?:[|;&)]|$)"),
      Pattern.compile("git\\s+add\\s+-A\\b"),
      Pattern.compile("git\\s+add\\s+--all\\b"));

  private static boolean isWholeTreeAdd(String line) {
    return WHOLE_TREE_ADD_PATTERNS.stream().anyMatch(pattern -> pattern.matcher(line).find());
  }

  @Test
  void repositoryAutomationDefaultsAreOptIn() throws IOException {
    Path root = repositoryRoot();
    String extensions = Files.readString(root.resolve(".specify/extensions.yml"));
    String extension = Files.readString(root.resolve(".specify/extensions/git/extension.yml"));
    String config = Files.readString(root.resolve(".specify/extensions/git/git-config.yml"));
    String template = Files.readString(root.resolve(".specify/extensions/git/config-template.yml"));

    assertTrue(extensions.contains("auto_execute_hooks: false"),
        "extension hooks must not auto-execute by default");
    assertFalse(extensions.contains("optional: false"),
        "no extension hook may be mandatory");
    assertFalse(extension.contains("optional: false"),
        "no git-extension hook may be mandatory");
    for (String content : List.of(config, template)) {
      assertTrue(content.contains("install: false"), "hook installation must be opt-in");
      assertTrue(content.contains("auto_execute: false"), "auto-execution must be opt-in");
      assertTrue(content.contains("fetch: false"), "network fetch must be opt-in");
      assertTrue(content.contains("default: false"), "auto-commit must be opt-in");
    }
  }

  @Test
  void noAutomationScriptStagesTheWholeWorktree() throws IOException {
    List<Path> scripts = automationScripts();
    assertFalse(scripts.isEmpty(), "expected Git automation scripts to guard");

    for (Path script : scripts) {
      List<String> executableLines = Files.readAllLines(script).stream()
          .filter(line -> !line.trim().startsWith("#"))
          .filter(line -> !line.trim().startsWith("*"))
          .toList();
      for (String line : executableLines) {
        assertFalse(isWholeTreeAdd(line),
            () -> script + " must not stage the whole worktree: " + line.trim());
      }
    }
  }

  @Test
  void networkFetchAndTempCleanupAreGuarded() throws IOException {
    Path root = repositoryRoot();
    for (String scriptName : List.of(
        "scripts/bash/create-new-feature-branch.sh",
        "scripts/powershell/create-new-feature-branch.ps1",
        "scripts/python/create_new_feature_branch.py")) {
      String content = Files.readString(root.resolve(".specify/extensions/git").resolve(scriptName));
      assertTrue(content.contains("SPECKIT_GIT_FETCH"),
          () -> scriptName + " must require explicit opt-in for git fetch");
    }

    String bash = Files.readString(root.resolve(
        ".specify/extensions/git/scripts/bash/auto-commit.sh"));
    String powerShell = Files.readString(root.resolve(
        ".specify/extensions/git/scripts/powershell/auto-commit.ps1"));
    assertTrue(bash.contains("speckit-commit-message-*"),
        "Bash cleanup must be scoped to hook-created message files");
    assertTrue(powerShell.contains("speckit-commit-message-*"),
        "PowerShell cleanup must be scoped to hook-created message files");
    assertFalse(bash.contains("rm -f \"$_message_file\""),
        "Bash must not delete an arbitrary caller-supplied message path");
    assertFalse(powerShell.contains("Remove-Item -Path $MessageFile"),
        "PowerShell must not delete an arbitrary caller-supplied message path");
  }

  @Test
  void wholeTreeAddDetectorCoversAllUnscopedForms() throws Exception {
    java.lang.reflect.Method detector =
        GitAutomationSafetyTest.class.getDeclaredMethod("isWholeTreeAdd", String.class);
    detector.setAccessible(true);

    for (String line : List.of(
        "git add .",
        "git add .  ",
        "git add -A",
        "git add --all",
        "git add -A && git commit -m x",
        "git add --all; git commit -m x")) {
      assertTrue((Boolean) detector.invoke(null, line),
          () -> "must catch whole-tree staging: " + line);
    }
    for (String line : List.of(
        "git add -- .specify specs src",
        "git add -- README.md",
        "git status --short")) {
      assertFalse((Boolean) detector.invoke(null, line),
          () -> "must not flag scoped or unrelated command: " + line);
    }
  }

  private static List<Path> automationScripts() throws IOException {
    Path root = repositoryRoot().resolve(".specify/extensions/git/scripts");
    try (Stream<Path> files = Files.walk(root)) {
      return files
          .filter(Files::isRegularFile)
          .filter(path -> {
            String name = path.getFileName().toString();
            return name.endsWith(".sh") || name.endsWith(".ps1") || name.endsWith(".py");
          })
          .toList();
    }
  }

  private static Path repositoryRoot() {
    String override = System.getenv("NKST_REPO_ROOT");
    Path start = override != null && !override.isBlank()
        ? Paths.get(override)
        : Paths.get(System.getProperty("user.dir"));
    Path current = start.toAbsolutePath();
    while (current != null) {
      if (Files.exists(current.resolve(".git")) || Files.exists(current.resolve(".specify"))) {
        return current;
      }
      current = current.getParent();
    }
    throw new IllegalStateException("could not locate repository root from " + start);
  }
}
