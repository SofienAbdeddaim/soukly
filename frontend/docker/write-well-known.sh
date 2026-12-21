#!/bin/sh
# Writes the association files of the mobile app (MOB-05) into the directory given as argument,
# from the environment, so that links to the site open the app when it is installed:
#
#   assetlinks.json              Android App Links, from ANDROID_PACKAGE and ANDROID_CERT_SHA256
#   apple-app-site-association   iOS Universal Links, from IOS_APP_IDS
#
#   ANDROID_PACKAGE      application id of the Android app, for example tn.soukly.app
#   ANDROID_CERT_SHA256  SHA-256 fingerprints of the signing certificates, comma-separated
#                        (AA:BB:…, 32 bytes): the Play app signing key, and the upload key if needed
#   IOS_APP_IDS          app identifiers, comma-separated: <Apple team id>.<bundle id>
#
# Nothing is hard-coded: an empty variable means no file, and Caddy answers 404. The paths opened by
# the app are the same as in the Android intent filters (apps/mobile/android) and in DeepLinks
# (apps/mobile/src/app/native/deep-links.ts); everything else, the legal pages in particular,
# stays on the web site.
set -eu

out="${1:?usage: write-well-known.sh <output directory>}"
rm -rf "${out}"
mkdir -p "${out}"

fail() {
  echo "soukly-frontend: $1" >&2
  exit 1
}

# Prints the comma-separated list $1 as JSON strings, comma-separated, after checking each item
# against the extended regular expression $2.
json_list() {
  list="$1"
  pattern="$2"
  name="$3"
  separator=''
  old_ifs="${IFS}"
  IFS=','
  for item in ${list}; do
    item="$(printf '%s' "${item}" | tr -d ' ')"
    [ -n "${item}" ] || continue
    printf '%s' "${item}" | grep -Eq "${pattern}" || fail "${name}: invalid value '${item}'."
    printf '%s"%s"' "${separator}" "${item}"
    separator=', '
  done
  IFS="${old_ifs}"
}

android_package="${ANDROID_PACKAGE:-}"
android_certs="$(printf '%s' "${ANDROID_CERT_SHA256:-}" | tr 'a-f' 'A-F')"
if [ -n "${android_package}" ] || [ -n "${android_certs}" ]; then
  [ -n "${android_package}" ] || fail "ANDROID_CERT_SHA256 is set without ANDROID_PACKAGE."
  [ -n "${android_certs}" ] || fail "ANDROID_PACKAGE is set without ANDROID_CERT_SHA256."
  printf '%s' "${android_package}" | grep -Eq '^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$' \
    || fail "ANDROID_PACKAGE: invalid application id '${android_package}'."
  fingerprints="$(json_list "${android_certs}" '^([0-9A-F]{2}:){31}[0-9A-F]{2}$' ANDROID_CERT_SHA256)"
  [ -n "${fingerprints}" ] || fail "ANDROID_CERT_SHA256 has no fingerprint."
  cat > "${out}/assetlinks.json" <<EOF
[
  {
    "relation": ["delegate_permission/common.handle_all_urls"],
    "target": {
      "namespace": "android_app",
      "package_name": "${android_package}",
      "sha256_cert_fingerprints": [${fingerprints}]
    }
  }
]
EOF
  echo "soukly-frontend: assetlinks.json written for ${android_package}"
fi

ios_ids="$(json_list "${IOS_APP_IDS:-}" '^[A-Z0-9]{10}\.[A-Za-z0-9-]+(\.[A-Za-z0-9-]+)*$' IOS_APP_IDS)"
if [ -n "${ios_ids}" ]; then
  # One component per language: "*" also matches "/", so "/*/listings/*" would be too wide.
  components=''
  for lang in fr ar en; do
    components="${components}
          { \"/\": \"/${lang}/listings/*\" },
          { \"/\": \"/${lang}/account/verify-email*\" },
          { \"/\": \"/${lang}/account/reset-password*\" },"
  done
  cat > "${out}/apple-app-site-association" <<EOF
{
  "applinks": {
    "details": [
      {
        "appIDs": [${ios_ids}],
        "components": [${components}
          { "/": "/r/*" },
          { "/": "/oauth/facebook/callback" },
          { "/": "/oauth/instagram/callback" }
        ]
      }
    ]
  }
}
EOF
  echo "soukly-frontend: apple-app-site-association written for ${ios_ids}"
fi
