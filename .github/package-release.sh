#!/usr/bin/env bash
set -euo pipefail
tools="$ANDROID_HOME/build-tools/34.0.0"
out=app/build/outputs/apk/release
version=$(jq -er '.elements[0].versionName' "$out/output-metadata.json")
code=$(jq -er '.elements[0].versionCode' "$out/output-metadata.json")
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]
[[ "$code" =~ ^[1-9][0-9]*$ ]]
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
if [[ "$GITHUB_REF" == refs/tags/* ]]; then
    [[ "$GITHUB_REF_NAME" == "v$version" ]] || { echo "Expected v$version"; exit 1; }
    printf '%s' "${REZKATV_SIGNING_KEY:?Missing signing key}" | base64 --decode > "$tmp/key.pk8"
    unset REZKATV_SIGNING_KEY
    cert=.github/release.pem
else
    cert="$tmp/test.pem"
    openssl req -new -x509 -newkey rsa:2048 -nodes -subj /CN=Test -keyout "$tmp/test.key" -out "$cert"
    openssl pkcs8 -topk8 -nocrypt -in "$tmp/test.key" -outform DER -out "$tmp/key.pk8"
fi
"$tools/apksigner" sign --key "$tmp/key.pk8" --cert "$cert" --out RezkaTV.apk "$out/app-release-unsigned.apk"
"$tools/apksigner" verify --verbose --print-certs RezkaTV.apk
jq -n --arg version "$version" --argjson code "$code" --argjson size "$(stat -c%s RezkaTV.apk)" \
    --arg sha "$(sha256sum RezkaTV.apk | cut -d' ' -f1)" \
    '{versionCode:$code,versionName:$version,size:$size,sha256:$sha}' > update.json
cat update.json
