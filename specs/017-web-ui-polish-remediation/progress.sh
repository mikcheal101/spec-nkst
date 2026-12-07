#!/bin/bash
# progress.sh — realtime progress snapshot for spec 017-web-ui-polish-remediation.
# State comes straight from tasks.md checkboxes, so every run is current.
# Usage: bash specs/017-web-ui-polish-remediation/progress.sh
cd "$(dirname "$0")/../.." || exit 1
F="specs/017-web-ui-polish-remediation/tasks.md"

awk '
function num(s,   st) { st = index(s, " T"); return substr(s, st + 2, 3) + 0 }
function bar(d, t,   w, f, i, s) {
  w = 18; f = (t > 0) ? int(d / t * w + 0.5) : 0; s = ""
  for (i = 0; i < f; i++) s = s "█"
  for (i = f; i < w; i++) s = s "░"
  return s
}
/^- \[[Xx]\] T[0-9]+/ { n = num($0); done[n] = 1; all[n] = 1 }
/^- \[ \] T[0-9]+/   { n = num($0); all[n] = 1 }
END {
  g["Setup"] = "1 4"; g["Foundation"] = "5 9"
  g["US1 buttons"] = "10 19"; g["US2 profile"] = "20 26"
  g["US4 members"] = "27 31"; g["US3 church-detail"] = "32 36"
  g["US5 admins"] = "37 41"; g["US6 audit"] = "42 45"
  g["Release gate"] = "46 49"
  order[1]="Setup"; order[2]="Foundation"; order[3]="US1 buttons"
  order[4]="US2 profile"; order[5]="US4 members"; order[6]="US3 church-detail"
  order[7]="US5 admins"; order[8]="US6 audit"; order[9]="Release gate"
  td = 0; tt = 0
  printf "\n  017-web-ui-polish-remediation\n"
  printf "  ─────────────────────────────\n"
  for (k = 1; k <= 9; k++) {
    name = order[k]; split(g[name], r, " ")
    d = 0; t = 0
    for (n = r[1]; n <= r[2]; n++) if (all[n]) { t++; if (done[n]) d++ }
    td += d; tt += t
    pct = (t > 0) ? int(d / t * 100 + 0.5) : 0
    mark = (d == t) ? "✓" : (d > 0 ? "◐" : "○")
    printf("  %s %-14s %s %2d/%-2d %3d%%\n", mark, name, bar(d, t), d, t, pct)
  }
  pct = (tt > 0) ? int(td / tt * 100 + 0.5) : 0
  printf("  ─────────────────────────────\n")
  printf("  ★ TOTAL            %s %2d/%-2d %3d%%\n\n", bar(td, tt), td, tt, pct)

  # Live worker/blocked inference from checkbox state
  audit_open = 0; for (n = 42; n <= 45; n++) if (all[n] && !done[n]) audit_open = 1
  if (audit_open) printf("  🔄 RUNNING  US6 audit worker (T042–T045)\n")
  if (all[48] && !done[48]) printf("  🔄 RUNNING  T048 gates + QA-summary worker\n")
  if (all[46] && !done[46]) {
    if (audit_open) printf("  ⏳ QUEUED   T046 release gate (blocked: audit in flight)\n")
    else printf("  ▶ READY    T046 release gate\n")
  }
  if (all[49] && !done[49]) printf("  ⏳ QUEUED   T049 sign-off\n")
  printf("\n  REMAINING:\n")
  n = 0
  for (i = 1; i <= 49; i++) if (all[i] && !done[i]) {
    n++
    printf("    • T%03d\n", i)
  }
  if (n == 0) printf("    (none — all done 🎉)\n")
  printf("\n")
}' "$F"

echo "  IN-FLIGHT (touched in the last 60 min):"
find src/web/e2e src/web/src/pages src/web/src/shared/i18n src/web/src/shared/ui src/web/src/styles \
  -type f \( -name "*.ts" -o -name "*.tsx" -o -name "*.css" -o -name "*.json" \) \
  -mmin -60 2>/dev/null | tr '\n' '\0' | xargs -0 ls -lt 2>/dev/null | head -12 | awk '{print "    • " $NF}'
echo ""
