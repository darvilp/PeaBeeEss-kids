#!/usr/bin/env bash
# Maintainer-only. Run on a trusted computer after protecting the release environment.
set +x
set -euo pipefail
repo=darvilp/PeaBeeEss-kids
store=${1:?Pass the path to the encrypted signing backup}
password=${2:?Pass the path to the password file}
test -s "$store" && test -s "$password" || exit 1
gh api "repos/$repo/environments/release" --silent
for alias in legacy release; do
    keytool -list -keystore "$store" -storepass:file "$password" -alias "$alias" >/dev/null
done
base64 <"$store" | tr -d '\n\r' | gh secret set TV_KEYSTORE_B64 --env release --repo "$repo"
tr -d '\r\n' <"$password" | gh secret set TV_STORE_PASSWORD --env release --repo "$repo"
