# Contracts: Web-API Hygiene Cleanup

**Feature**: `015-web-api-hygiene-cleanup` | **Date**: 2026-12-06 | **Phase**: 1

This feature exposes no new product API. These contracts are the audit-record schemas that parallel reviewers MUST follow so findings merge into one consistent record. Field meanings, validation rules, and lifecycles are defined in [data-model.md](data-model.md).

## Contract Index

| Contract | File | Purpose |
|---|---|---|
| Hygiene Finding | [hygiene-finding.schema.json](hygiene-finding.schema.json) | Shape of a single audit observation |
| Icon Catalog Entry | [icon-catalog-entry.schema.json](icon-catalog-entry.schema.json) | Shape of one approved named icon |
| Convention Record | [convention-record.schema.json](convention-record.schema.json) | Single DTO/validation/error convention per backend service |
| Consolidation Record | [consolidation-record.schema.json](consolidation-record.schema.json) | Merged conflict-free output and gate-evidence index |

## Conformance Rules

1. Every finding submitted by a reviewer MUST validate against `hygiene-finding.schema.json` before merge.
2. Shared-component findings MUST use single ownership with `relatedFindings` cross-references; duplicate findings for the same location are rejected at merge.
3. New icon entries MUST carry specification-owner approval before the old usage is removed.
4. Convention-drift findings MUST reference the governing `convention-record` for that service.
5. The consolidation record MUST contain zero unresolved conflicts and complete `traceability` before sign-off.
