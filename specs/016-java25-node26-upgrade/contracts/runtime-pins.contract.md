# Pin Contract: Exact Runtime Versions

**Date**: 2026-12-06
**Feature**: `016-java25-node26-upgrade`

This contract is the single source of truth for every runtime pin. Implementation MUST match it exactly. Any deviation is a defect.

## Java 25 LTS

| Item | Exact value |
|------|-------------|
| Temurin build | `25.0.5.1+2` (upstream `25.0.5+8`) |
| Service runtime image | `eclipse-temurin:25.0.5.1_2-jre-noble` |
| Service build image | `maven:3.10.2-eclipse-temurin-25-noble` |
| Maven `java.version` | `25` |
| Maven wrapper `distributionUrl` (all three services) | `apache-maven-3.10.2` (verify URL resolves; else latest verified 3.10.x with note) |
| Maven compiler source/target | `25` |
| CI `setup-java` distribution | `temurin` |
| CI `JAVA_VERSION` | exact Temurin build that resolves to 25.0.5.1 |

## Node.js 26 LTS

| Item | Exact value |
|------|-------------|
| Node.js version | `26.14.0` |
| npm version (engines) | `11.21.3` |
| Web build image | `node:26.14.0-alpine` |
| `.nvmrc` content | `26.14.0` |
| `package.json` engines (web and mobile) | `{"node": "26.14.0", "npm": "11.21.3"}` |
| CI `NODE_VERSION` | `26.14.0` |

## Forbidden references

No file in the repository may reference:

- `node:20` in any tag form, `NODE_VERSION` 20 or 22, Node.js 20 or 22 engines.
- Java 17 or 21 in poms, Dockerfiles, wrapper properties, or workflows.
- Any end-of-life or non-LTS runtime in any pinned surface.

## Node.js 24 exception path

Node.js 26.14.0 is the default in every surface. Node.js 24 is permitted for one surface only when a verification run proves a dependency requires it. The exception MUST record owner, rationale, exact Node.js 24 version, and expiry date. The plan MUST return that surface to Node.js 26 when the dependency allows it.

A repository-wide search for these strings MUST return zero matches at each phase gate.
