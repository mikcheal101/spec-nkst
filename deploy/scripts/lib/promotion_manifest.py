#!/usr/bin/env python3
"""Build and verify the signed promotion-evidence manifest.

Owner scripts emit one JSON evidence file per run (see ``write_evidence`` in
``deploy/scripts/verify-*.sh``).  Neither the JSON files nor loose text files
are trusted by the promotion gate.  This module converts owner evidence into
per-check ``<check>.result`` files, hashes them into a manifest, and (when
``PROMOTION_MANIFEST_KEY`` is set) HMAC-signs the manifest so a result cannot be
copied between environments or edited by hand.

Two subcommands:

``build``   convert owner JSON evidence into results + manifest
``verify``  validate a manifest against the results, the deployment target,
            and the signing key

Exit codes: 0 success, 1 verification failure, 2 usage/IO error.
"""
from __future__ import annotations

import argparse
import glob
import hashlib
import hmac
import json
import os
import sys
from datetime import datetime, timezone

MANIFEST_VERSION = 1
ALGORITHM = "HMAC-SHA256"

CANONICAL_CHECKS = [
    "public-tls",
    "http-redirect",
    "internal-mtls",
    "dependency-connectivity",
    "probe-behavior",
    "secret-sourcing",
    "secret-rotation",
    "backup-restore-readiness",
    "migration-gate",
    "authz-boundaries",
    "promotion-gate",
    "storage-encryption",
    "availability-sli",
    "observability-alerting",
    "internal-surface-exposure",
    "rollout-timing",
]

PASS_STATUSES = {"pass"}
FAIL_STATUSES = {"fail", "missing", "stale", "error", "not-run"}


def die(message: str, code: int = 2) -> "None":
    print(f"[promotion-manifest] ERROR: {message}", file=sys.stderr)
    raise SystemExit(code)


def sha256_file(path: str) -> str:
    digest = hashlib.sha256()
    with open(path, "rb") as handle:
        for chunk in iter(lambda: handle.read(65536), b""):
            digest.update(chunk)
    return digest.hexdigest()


def canonical_json(payload: dict) -> bytes:
    return json.dumps(payload, sort_keys=True, separators=(",", ":")).encode("utf-8")


def sign(payload: dict, key: str) -> str:
    unsigned = {k: v for k, v in payload.items() if k != "signature"}
    return hmac.new(key.encode("utf-8"), canonical_json(unsigned), hashlib.sha256).hexdigest()


def parse_result(path: str) -> dict:
    """Parse ``<check>.result``: first line status, then key=value metadata."""
    with open(path, encoding="utf-8") as handle:
        lines = handle.read().splitlines()
    if not lines:
        return {"status": "missing", "metadata": {}, "notes": ""}
    metadata: dict[str, str] = {}
    notes: list[str] = []
    for line in lines[1:]:
        if "=" in line and " " not in line.split("=", 1)[0]:
            key, value = line.split("=", 1)
            if key.isidentifier() or "-" in key or "_" in key:
                metadata[key] = value
                continue
        notes.append(line)
    return {
        "status": lines[0].strip(),
        "metadata": metadata,
        "notes": " ".join(n.strip() for n in notes if n.strip())[:600],
    }


def _normalize(status: str) -> str:
    status = (status or "").strip().lower()
    if status in PASS_STATUSES:
        return "pass"
    if status == "skipped":
        return "skipped"
    if status in FAIL_STATUSES:
        return "fail"
    return "fail"


def _aggregate(items: list[dict]) -> tuple[str, str]:
    """A contract check passes only if every contributing sub-check passed."""
    if not items:
        return "missing", "no owner evidence produced for this check"
    statuses = [_normalize(item.get("status", "")) for item in items]
    failed = [i for i, s in enumerate(statuses) if s == "fail"]
    skipped = [i for i, s in enumerate(statuses) if s == "skipped"]
    if failed:
        names = ", ".join(items[i].get("name", "?") for i in failed)
        return "fail", f"failed sub-checks: {names}"
    if skipped:
        # Promotion mode: a check that did not run is not a pass.
        names = ", ".join(items[i].get("name", "?") for i in skipped)
        return "fail", f"skipped sub-checks cannot pass a promotion: {names}"
    details = "; ".join(
        f"{item.get('name', '?')}: {item.get('actual', item.get('expected', ''))}"
        for item in items
    )
    return "pass", details[:600]


def collect_evidence(evidence_dir: str, environment: str) -> tuple[dict, dict]:
    groups: dict[str, list[dict]] = {}
    sources: dict[str, set[str]] = {}
    pattern = os.path.join(evidence_dir, "*.json")
    for path in sorted(glob.glob(pattern)):
        if os.path.basename(path) in {"manifest.json", "checks-manifest.json"}:
            continue
        try:
            with open(path, encoding="utf-8") as handle:
                record = json.load(handle)
        except (OSError, json.JSONDecodeError) as exc:
            print(f"[promotion-manifest] WARNING: ignoring {path}: {exc}", file=sys.stderr)
            continue
        if not isinstance(record, dict) or "checks" not in record:
            continue
        if record.get("environment") not in (None, environment):
            print(
                f"[promotion-manifest] WARNING: {path} is for environment "
                f"{record.get('environment')!r}, expected {environment!r}; ignoring",
                file=sys.stderr,
            )
            continue
        for check in record.get("checks", []):
            contract = check.get("contractCheck") or check.get("check")
            if not contract:
                continue
            groups.setdefault(contract, []).append(check)
            sources.setdefault(contract, set()).add(os.path.basename(path))
    return groups, sources


def build(args: argparse.Namespace) -> int:
    groups, sources = collect_evidence(args.evidence_dir, args.environment)
    unknown = sorted(set(groups) - set(CANONICAL_CHECKS))
    if unknown:
        die(f"evidence references non-contract checks: {', '.join(unknown)}")

    os.makedirs(args.results_dir, exist_ok=True)
    executed_at = datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
    manifest_results: dict[str, dict] = {}

    for check in CANONICAL_CHECKS:
        items = groups.get(check, [])
        status, detail = _aggregate(items)
        source_names = ",".join(sorted(sources.get(check, set()))) or "none"
        result = {
            "status": status,
            "check": check,
            "environment": args.environment,
            "namespace": args.namespace,
            "release": args.release,
            "chartVersion": args.chart_version,
            "appVersion": args.app_version,
            "revision": args.revision,
            "images": args.images,
            "executedAt": executed_at,
            "runner": args.runner,
            "source": source_names,
            "notes": detail,
        }
        body = "\n".join(
            [
                status,
                f"check={check}",
                f"environment={args.environment}",
                f"namespace={args.namespace}",
                f"release={args.release}",
                f"chartVersion={args.chart_version}",
                f"appVersion={args.app_version}",
                f"revision={args.revision}",
                f"images={args.images}",
                f"executedAt={executed_at}",
                f"runner={args.runner}",
                f"source={source_names}",
                f"notes={detail}",
                "",
            ]
        )
        target = os.path.join(args.results_dir, f"{check}.result")
        tmp = f"{target}.tmp.{os.getpid()}"
        with open(tmp, "w", encoding="utf-8") as handle:
            handle.write(body)
        os.chmod(tmp, 0o600)
        os.replace(tmp, target)
        manifest_results[check] = {
            "status": status,
            "sha256": sha256_file(target),
            "source": source_names,
            "notes": detail,
        }
        if status != "pass":
            print(f"[promotion-manifest] {check}: {status} ({detail})", file=sys.stderr)

    overall = "pass" if all(r["status"] == "pass" for r in manifest_results.values()) else "fail"
    manifest = {
        "manifestVersion": MANIFEST_VERSION,
        "environment": args.environment,
        "namespace": args.namespace,
        "release": args.release,
        "chartVersion": args.chart_version,
        "appVersion": args.app_version,
        "revision": args.revision,
        "images": args.images,
        "executedAt": executed_at,
        "runner": args.runner,
        "kubeContext": args.kube_context,
        "clusterUid": args.cluster_uid,
        "results": manifest_results,
        "overallResult": overall,
        "signed": False,
        "algorithm": None,
        "signature": None,
    }
    key = os.environ.get("PROMOTION_MANIFEST_KEY", "")
    if key:
        manifest["signed"] = True
        manifest["algorithm"] = ALGORITHM
        manifest["signature"] = sign(manifest, key)

    manifest_path = os.path.join(args.results_dir, "manifest.json")
    tmp = f"{manifest_path}.tmp.{os.getpid()}"
    with open(tmp, "w", encoding="utf-8") as handle:
        json.dump(manifest, handle, indent=2, sort_keys=True)
        handle.write("\n")
    os.chmod(tmp, 0o600)
    os.replace(tmp, manifest_path)

    print(manifest_path)
    print(f"[promotion-manifest] overall result: {overall} (signed={manifest['signed']})", file=sys.stderr)
    return 0 if overall == "pass" else 1


def verify(args: argparse.Namespace) -> int:
    errors: list[str] = []
    try:
        with open(args.manifest, encoding="utf-8") as handle:
            manifest = json.load(handle)
    except (OSError, json.JSONDecodeError) as exc:
        die(f"cannot read manifest {args.manifest}: {exc}")

    if manifest.get("manifestVersion") != MANIFEST_VERSION:
        errors.append(f"unsupported manifestVersion {manifest.get('manifestVersion')!r}")
    for field, expected in (
        ("environment", args.environment),
        ("namespace", args.namespace),
        ("release", args.release),
    ):
        if manifest.get(field) != expected:
            errors.append(
                f"manifest {field}={manifest.get(field)!r} does not match target {expected!r}"
            )
    if manifest.get("chartVersion") != args.chart_version:
        errors.append(
            f"manifest chartVersion={manifest.get('chartVersion')!r} does not match "
            f"deployed chart {args.chart_version!r}"
        )
    if args.revision and manifest.get("revision") != args.revision:
        errors.append(
            f"manifest revision={manifest.get('revision')!r} does not match live revision {args.revision!r}"
        )
    if args.images and manifest.get("images") != args.images:
        errors.append("manifest image digests do not match the deployed release")

    key = os.environ.get("PROMOTION_MANIFEST_KEY", "")
    if key:
        expected = sign(manifest, key)
        if not hmac.compare_digest(str(manifest.get("signature") or ""), expected):
            errors.append("manifest signature is invalid (tampered or signed with another key)")
        elif manifest.get("signed") is not True:
            errors.append("manifest carries a signature but is not marked signed")
    else:
        if manifest.get("signed") is True:
            errors.append(
                "manifest is signed but PROMOTION_MANIFEST_KEY is not set; cannot verify"
            )

    results = manifest.get("results") or {}
    missing = [c for c in CANONICAL_CHECKS if c not in results]
    extra = [c for c in results if c not in CANONICAL_CHECKS]
    if missing:
        errors.append(f"manifest is missing results for: {', '.join(missing)}")
    if extra:
        errors.append(f"manifest contains non-contract results: {', '.join(extra)}")

    observed_overall = "pass"
    for check in CANONICAL_CHECKS:
        entry = results.get(check)
        if not entry:
            observed_overall = "fail"
            continue
        path = os.path.join(args.results_dir, f"{check}.result")
        if not os.path.isfile(path):
            errors.append(f"{check}: result file missing at {path}")
            observed_overall = "fail"
            continue
        actual_sha = sha256_file(path)
        if not hmac.compare_digest(str(entry.get("sha256") or ""), actual_sha):
            errors.append(f"{check}: result file hash does not match the manifest")
        parsed = parse_result(path)
        meta = parsed["metadata"]
        if parsed["status"] != entry.get("status"):
            errors.append(
                f"{check}: status {parsed['status']!r} does not match manifest {entry.get('status')!r}"
            )
        if meta.get("check") != check:
            errors.append(f"{check}: result file is bound to check {meta.get('check')!r}")
        for field in ("environment", "namespace", "release"):
            if meta.get(field) != manifest.get(field):
                errors.append(
                    f"{check}: result {field}={meta.get(field)!r} does not match manifest "
                    f"{manifest.get(field)!r}"
                )
        if meta.get("executedAt") != manifest.get("executedAt"):
            errors.append(f"{check}: result executedAt does not match the manifest")
        if parsed["status"] != "pass":
            observed_overall = "fail"

    if manifest.get("overallResult") != observed_overall:
        errors.append(
            f"manifest overallResult={manifest.get('overallResult')!r} but results compute {observed_overall!r}"
        )

    if errors:
        for error in errors:
            print(f"[promotion-manifest] INVALID: {error}", file=sys.stderr)
        return 1
    print(
        json.dumps(
            {
                "environment": manifest["environment"],
                "namespace": manifest["namespace"],
                "release": manifest["release"],
                "chartVersion": manifest["chartVersion"],
                "revision": manifest.get("revision"),
                "signed": bool(manifest.get("signed")),
                "kubeContext": manifest.get("kubeContext"),
                "clusterUid": manifest.get("clusterUid"),
                "overallResult": observed_overall,
            }
        )
    )
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="command", required=True)

    build_parser = sub.add_parser("build", help="convert owner evidence into results + manifest")
    build_parser.add_argument("--evidence-dir", required=True)
    build_parser.add_argument("--results-dir", required=True)
    build_parser.add_argument("--environment", required=True)
    build_parser.add_argument("--namespace", required=True)
    build_parser.add_argument("--release", required=True)
    build_parser.add_argument("--chart-version", required=True)
    build_parser.add_argument("--app-version", required=True)
    build_parser.add_argument("--revision", default="unknown")
    build_parser.add_argument("--images", default="")
    build_parser.add_argument("--runner", default="unknown")
    build_parser.add_argument("--kube-context", default="")
    build_parser.add_argument("--cluster-uid", default="")
    build_parser.set_defaults(func=build)

    verify_parser = sub.add_parser("verify", help="verify a manifest and its results")
    verify_parser.add_argument("--manifest", required=True)
    verify_parser.add_argument("--results-dir", required=True)
    verify_parser.add_argument("--environment", required=True)
    verify_parser.add_argument("--namespace", required=True)
    verify_parser.add_argument("--release", required=True)
    verify_parser.add_argument("--chart-version", required=True)
    verify_parser.add_argument("--revision", default="")
    verify_parser.add_argument("--images", default="")
    verify_parser.set_defaults(func=verify)

    args = parser.parse_args()
    return args.func(args)


if __name__ == "__main__":
    raise SystemExit(main())
