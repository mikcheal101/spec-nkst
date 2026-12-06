# Mobile Typed Icon Module

## Purpose

This module is the single approved home for icons in the mobile app.
It satisfies FR-002, FR-003, and FR-016.
No icon data lives outside this directory.
Do not add raw path strings or ad-hoc emblem characters elsewhere.

## Scaffold shape

The module uses typed placeholder components.
`package.json` lists no `react-native-svg` dependency.
The task forbids new dependencies and lockfile changes.
So each icon renders a neutral placeholder box today.
T023 replaces each placeholder body with real vector rendering.
Names and props stay identical, so call sites do not change.

## Shared props

All icons accept `IconProps` (`IconProps.ts`):

- `size`: edge length in points. Default is 24.
- `color`: outline color. It becomes the stroke color in T023.
- `decorative`: true hides the icon from assistive technology. Default is false.
- `accessibleLabel`: label for a meaningful icon. Default is the catalog label.
- `testID`: stable test identifier. Default is the catalog test ID.

## Accessibility rules

A meaningful icon sets `accessible={true}`, role `image`, and an accessibility label.
A decorative icon sets `accessible={false}` and hides its subtree.
These rules are final. T023 keeps them unchanged.

## Catalog — FR-002 source list

These icons replace raw graphic path strings.
The T002 inventory found zero raw path strings in the app.
These entries are placeholders for the T021 owner-approved catalog.
T023 adds the vector data.

| Name | Meaning | Decorative | Default label | Default test ID |
|---|---|---|---|---|
| ChurchIcon | Identifies a church option in the church list | false | Church | icon-church |
| CheckIcon | Marks a confirmed or selected state | false | Confirmed | icon-check |

## Catalog — FR-003 source list

These icons replace ad-hoc symbol characters used as icons.
The T002 inventory found zero emblem characters in the app.
These entries are placeholders for the T021 owner-approved catalog.
T023 adds the final glyphs.

| Name | Meaning | Decorative | Default label | Default test ID |
|---|---|---|---|---|
| UserIcon | Marks the username field | false | Username | icon-user |
| LockIcon | Adorns the password field; the field label carries the meaning | true | none | icon-lock |
| AlertIcon | Signals an error message | false | Error | icon-alert |

## Approval gate

The specification owner approves each new named icon.
Do not use an icon at a new site before approval.
Record the approval in the T021 icon catalog entry.

## Scope note

This task creates the scaffold only.
It replaces no usages. T023 does the replacement.
