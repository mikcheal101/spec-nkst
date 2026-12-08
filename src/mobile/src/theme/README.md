# Mobile Theme

This document follows ASD-STE100.

## Purpose

This directory holds the mobile design tokens. It is the single home for
colors, spacing, radius, and type sizes. Task T010 creates it. Tasks T016
and T017 relocate magic values into it.

## Rule (token-then-utility, from R-04)

- Use a token from `tokens.ts` when the value is a color, a spacing, a
  radius, or a shadow.
- Use a named utility (a named `StyleSheet` composition) when the value is
  a recurring composition of tokens.
- Delete the magic value at the call site after relocation.
- Do not make every hack a token. Do not make every token a class.

## Relocation targets

| Magic value (observed) | Token |
|---|---|
| `#fff` background, `#fff` text | `colors.surface`, `colors.onPrimary` |
| `#f9f9f9` button background | `colors.surfaceMuted` |
| `#ccc` border, `#ccc` disabled fill | `colors.line` |
| `#666` message text | `colors.textSecondary` |
| `#0066ff` submit background | `colors.primary` |
| `#f0f0f0` switch thumb | `colors.switchThumb` |
| `#e0e0e0` switch track | `colors.switchTrack` |
| `red` error text | `colors.error` (`#B00020`: `#FF0000` fails WCAG 1.4.3 on white) |
| `#1a1a1a` primary text on light fills | `colors.text` |
| Padding `20`, `15`, `12`, `8`, `5` | `spacing.screen`, `spacing.group`, `spacing.button`, `spacing.control`, `spacing.labelGap` |
| Font sizes `24`, `18`, `16` | `typography.title`, `typography.message`, `typography.body` |
| Radius `4` | `radius.control` |

## Acceptance

Reviewer-approved visual parity decides acceptance. Snapshots on critical
journeys give evidence. Pixel-perfect identity with old magic values is not
required.
