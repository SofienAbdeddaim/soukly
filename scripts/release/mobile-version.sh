#!/usr/bin/env bash
# Store version of the mobile app (MOB-08), for the build-mobile workflow.
#   mobile-version.sh <git ref> <run number> <dev|production>
# Prints two lines for $GITHUB_OUTPUT:
#   name=<X.Y.Z>   versionName (Android) and CFBundleShortVersionString (iOS)
#   code=<n>       versionCode (Android) and CFBundleVersion (iOS): the run number, always higher
# The name is the version tag the workflow runs on (refs/tags/vX.Y.Z -> X.Y.Z). A production build
# must run on a tag. A dev build may run on a branch: it takes the version that follows the last tag
# (patch), because the stores close a version to new builds once it is released.
set -euo pipefail

ref="${1:-}"
run="${2:-}"
environment="${3:-}"
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

if [[ -z "${ref}" || -z "${run}" ]]; then
  echo "usage: mobile-version.sh <git ref> <run number> <dev|production>" >&2
  exit 2
fi
case "${environment}" in
  dev | production) ;;
  *) echo "mobile-version: unknown environment '${environment}' (dev or production)" >&2; exit 2 ;;
esac

# Google Play refuses a versionCode above 2100000000.
if ! [[ "${run}" =~ ^[1-9][0-9]{0,9}$ ]] || (( run > 2100000000 )); then
  echo "mobile-version: the run number must be a whole number from 1 to 2100000000, not '${run}'" >&2
  exit 1
fi

if [[ "${ref}" =~ ^refs/tags/v([0-9]+\.[0-9]+\.[0-9]+)$ ]]; then
  name="${BASH_REMATCH[1]}"
elif [[ "${environment}" == production ]]; then
  echo "mobile-version: a production build runs on a version tag vX.Y.Z (started on ${ref})" >&2
  exit 1
else
  next="$(bash "${here}/version.sh" next patch)"
  name="${next#v}"
fi

echo "name=${name}"
echo "code=${run}"
