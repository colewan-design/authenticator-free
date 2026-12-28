#!/usr/bin/env bash
# Publish the website (site/) and the signed release APK to authenticator.salidumay.com.
#
#   bash deploy/publish.sh               # routine publish
#   bash deploy/publish.sh --provision   # first time: also install the nginx vhost
#
# Run from the project root in Git Bash, after `./gradlew assembleRelease`.
# Uses the `xponent` SSH alias (root@187.124.138.58, key auth); override with HOST=.
# Remote paths only ever appear inside quoted remote commands, so Git Bash's
# path conversion cannot rewrite them.
set -euo pipefail

HOST="${HOST:-xponent}"
REMOTE=/var/www/authenticator
APK=app/build/outputs/apk/release/app-release.apk
# SHA-256 of the release signing certificate. A publish signed with any other key
# would install as a different app for nobody and fail as an update for everybody.
EXPECTED_CERT=406cdb91e4c3b395b7e53b2b12f3925a6420f5a120f00d7032438797976b66bc

cd "$(dirname "$0")/.."

VERSION=$(sed -n 's/.*versionName = "\([^"]*\)".*/\1/p' app/build.gradle.kts | head -1)
[ -n "$VERSION" ] || { echo "versionName not found in app/build.gradle.kts" >&2; exit 1; }
[ -f "$APK" ] || { echo "$APK missing: run ./gradlew assembleRelease first" >&2; exit 1; }

SDK="${ANDROID_HOME:-$HOME/AppData/Local/Android/Sdk}"
APKSIGNER=$(ls -d "$SDK"/build-tools/*/ | sort -V | tail -1)apksigner.bat
CERT=$("$APKSIGNER" verify --print-certs "$APK" | sed -n 's/^Signer #1 certificate SHA-256 digest: //p')
[ "$CERT" = "$EXPECTED_CERT" ] || { echo "APK is not signed with the release key (got: ${CERT:-none})" >&2; exit 1; }

# The page names the APK's checksum; refuse to publish a page that lies about it.
SUM=$(sha256sum "$APK" | cut -d' ' -f1)
grep -q "$SUM" site/index.html || { echo "site/index.html does not show this APK's SHA-256 ($SUM)" >&2; exit 1; }
grep -q "authenticator-$VERSION.apk" site/index.html || { echo "site/index.html does not link authenticator-$VERSION.apk" >&2; exit 1; }

STAMP=$(date +%Y%m%d-%H%M%S)
STAGE=$(mktemp -d)
trap 'rm -rf "$STAGE"' EXIT
mkdir -p "$STAGE/site" "$STAGE/downloads"
cp -R site/. "$STAGE/site/"
cp "$APK" "$STAGE/downloads/authenticator-$VERSION.apk"

if [ "${1:-}" = "--provision" ]; then
  echo "== provisioning nginx vhost"
  ssh "$HOST" "test ! -e /etc/nginx/sites-available/authenticator" \
    || { echo "vhost already installed (certbot may have edited it); not overwriting" >&2; exit 1; }
  ssh "$HOST" "cat > /etc/nginx/sites-available/authenticator" < deploy/nginx/authenticator.conf
  ssh "$HOST" "mkdir -p $REMOTE/releases $REMOTE/downloads \
    && ln -s /etc/nginx/sites-available/authenticator /etc/nginx/sites-enabled/authenticator"
fi

echo "== uploading release $STAMP (version $VERSION)"
tar -C "$STAGE" -cf - site downloads | ssh "$HOST" "set -e
  mkdir -p $REMOTE/releases/$STAMP $REMOTE/downloads
  tmp=\$(mktemp -d); tar -C \$tmp -xf -
  cp -R \$tmp/site/. $REMOTE/releases/$STAMP/
  cp \$tmp/downloads/authenticator-$VERSION.apk $REMOTE/downloads/
  rm -rf \$tmp
  ln -sfn authenticator-$VERSION.apk $REMOTE/downloads/authenticator-latest.apk
  ln -sfn releases/$STAMP $REMOTE/current.new && mv -T $REMOTE/current.new $REMOTE/current
  ls -1dt $REMOTE/releases/* | tail -n +4 | xargs -r rm -rf
  chmod -R a+rX $REMOTE
  nginx -t && systemctl reload nginx"

echo "== published: https://authenticator.salidumay.com"
