#!/usr/bin/env bash
# Tests of mobile-version.sh (MOB-08) on a throwaway git repository.
#   bash scripts/release/mobile-version.test.sh
set -uo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
WORK="$(mktemp -d)"
trap 'rm -rf "${WORK}"' EXIT
cd "${WORK}" || exit 1
git init -q -b main .
git config user.email test@example.test
git config user.name test
git commit -q --allow-empty -m "first"

failures=0
expect() { # expect <name> <expected> <actual>
  if [[ "$3" == "$2" ]]; then
    echo "ok   $1"
  else
    printf 'FAIL %s\n     expected: %s\n     actual:   %s\n' "$1" "$2" "$3"
    failures=$((failures + 1))
  fi
}
mv_() { bash "${HERE}/mobile-version.sh" "$@" 2>/dev/null; }
status() { bash "${HERE}/mobile-version.sh" "$@" >/dev/null 2>&1; echo $?; }

expect "dev branch without tags" $'name=0.1.0\ncode=7' "$(mv_ refs/heads/main 7 dev)"
git tag v1.2.3
expect "tag gives the name" $'name=1.2.3\ncode=42' "$(mv_ refs/tags/v1.2.3 42 production)"
expect "tag in dev too" $'name=1.2.3\ncode=42' "$(mv_ refs/tags/v1.2.3 42 dev)"
expect "dev branch takes the next patch" $'name=1.2.4\ncode=43' "$(mv_ refs/heads/main 43 dev)"
expect "production refuses a branch" 1 "$(status refs/heads/main 43 production)"
expect "production refuses another tag" 1 "$(status refs/tags/release-1 43 production)"
expect "unknown environment" 2 "$(status refs/tags/v1.2.3 1 staging)"
expect "missing run number" 2 "$(status refs/tags/v1.2.3 '' dev)"
expect "run number zero" 1 "$(status refs/tags/v1.2.3 0 dev)"
expect "run number not a number" 1 "$(status refs/tags/v1.2.3 1a dev)"
expect "run number above the Play limit" 1 "$(status refs/tags/v1.2.3 2100000001 dev)"
expect "run number at the Play limit" $'name=1.2.3\ncode=2100000000' "$(mv_ refs/tags/v1.2.3 2100000000 dev)"

if ((failures > 0)); then
  echo "${failures} test(s) failed"
  exit 1
fi
echo "all mobile-version tests passed"
