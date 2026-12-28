#!/bin/sh
# Entry point of the front-end image (DEP-01): writes the federation manifest from
# PUBLIC_BASE_URL, then starts Caddy. Every remote found in /srv/remotes gets an entry:
#   { "mfe-account": "<PUBLIC_BASE_URL>/remotes/mfe-account/remoteEntry.json", ... }
# The legal pages (LEG-01) are copied to /srv/runtime/legal with their contact address:
# LEGAL_CONTACT_EMAIL, else privacy@<host of PUBLIC_BASE_URL>.
# The association files of the mobile app (MOB-05) are written to /srv/runtime/.well-known by
# write-well-known.sh, from ANDROID_PACKAGE, ANDROID_CERT_SHA256 and IOS_APP_IDS.
# Link previews and search engines: /srv/runtime/share holds the page of a listing (the shell's
# index.html whose <title> becomes the template share/meta.html), the sitemap template and a
# robots.txt that points to the sitemap of PUBLIC_BASE_URL.
# The runtime configuration of the shell (/srv/runtime/runtime-config.json) holds META_PIXEL_ID, the
# Meta Pixel of this environment (TRK-01); empty: no Pixel and no cookie banner. It also holds
# APP_VERSION, the version shown in the footer.
set -eu

if [ -z "${PUBLIC_BASE_URL:-}" ]; then
  echo "soukly-frontend: the environment variable PUBLIC_BASE_URL is missing (for example https://dev.203-0-113-10.sslip.io)." >&2
  exit 1
fi

base_url="${PUBLIC_BASE_URL%/}"
case "${base_url}" in
  http://* | https://*) ;;
  *)
    echo "soukly-frontend: PUBLIC_BASE_URL must start with http:// or https:// (got '${PUBLIC_BASE_URL}')." >&2
    exit 1
    ;;
esac
# The value is written into JSON as is: refuse anything that would need escaping.
case "${base_url}" in
  *[\"\\\ ]* | *"$(printf '\t')"*)
    echo "soukly-frontend: PUBLIC_BASE_URL must not contain spaces, quotes or backslashes." >&2
    exit 1
    ;;
esac

manifest=/srv/runtime/federation.manifest.json
{
  printf '{'
  separator=''
  for dir in /srv/remotes/*/; do
    name="$(basename "${dir}")"
    printf '%s\n  "%s": "%s/remotes/%s/remoteEntry.json"' "${separator}" "${name}" "${base_url}" "${name}"
    separator=','
  done
  printf '\n}\n'
} > "${manifest}"

echo "soukly-frontend: federation manifest written for ${base_url}"

pixel_id="${META_PIXEL_ID:-}"
if [ -n "${pixel_id}" ] && ! printf '%s' "${pixel_id}" | grep -Eq '^[0-9]{5,20}$'; then
  echo "soukly-frontend: META_PIXEL_ID must be the numeric id of a Meta Pixel (got '${pixel_id}')." >&2
  exit 1
fi
# Version shown in the footer: the commit of the images (IMAGE_TAG, see compose.yml); empty: hidden.
app_version="${APP_VERSION:-}"
if ! printf '%s' "${app_version}" | grep -Eq '^[0-9A-Za-z._+-]{0,64}$'; then
  echo "soukly-frontend: APP_VERSION is not a version or a commit SHA: no version in the footer." >&2
  app_version=''
fi
printf '{\n  "metaPixelId": "%s",\n  "appVersion": "%s"\n}\n' "${pixel_id}" "${app_version}" \
  > /srv/runtime/runtime-config.json
if [ -n "${pixel_id}" ]; then
  echo "soukly-frontend: Meta Pixel ${pixel_id}, loaded only after the visitor's consent"
else
  echo "soukly-frontend: no Meta Pixel (META_PIXEL_ID is empty)"
fi

host="${base_url#*://}"
host="${host%%/*}"
host="${host%%:*}"
contact_email="${LEGAL_CONTACT_EMAIL:-privacy@${host}}"
# The address is written into HTML and into a sed expression: a plain address only.
if ! printf '%s' "${contact_email}" | grep -Eq '^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+$'; then
  echo "soukly-frontend: LEGAL_CONTACT_EMAIL must be a plain email address (got '${contact_email}')." >&2
  exit 1
fi
rm -rf /srv/runtime/legal
cp -r /srv/legal /srv/runtime/legal
find /srv/runtime/legal -name '*.html' -exec sed -i "s/__LEGAL_CONTACT_EMAIL__/${contact_email}/g" {} +
echo "soukly-frontend: legal pages written with the contact address ${contact_email}"
/usr/local/bin/write-well-known.sh /srv/runtime/.well-known

share=/srv/runtime/share
rm -rf "${share}"
mkdir -p "${share}"
cp /srv/share/meta.html /srv/share/sitemap.xml "${share}/"
if ! grep -q '<title>Soukly</title>' /srv/shell/index.html; then
  echo "soukly-frontend: <title>Soukly</title> not found in index.html, the listing pages get no link preview." >&2
fi
sed 's|<title>Soukly</title>|[[include "/meta.html"]]|' /srv/shell/index.html > "${share}/listing.html"
cat > "${share}/robots.txt" <<ROBOTS
User-agent: *
Disallow: /api/
Disallow: /oauth/
Disallow: /__share/
Disallow: /*/account/
Disallow: /*/publish
Allow: /

Sitemap: ${base_url}/sitemap.xml
ROBOTS
echo "soukly-frontend: listing page, sitemap and robots.txt written for ${base_url}"
exec caddy run --config /etc/caddy/Caddyfile --adapter caddyfile
