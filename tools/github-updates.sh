#!/usr/bin/env bash
# Legacy debug builds through v1.2.0 only. Use Settings or manual installation on v1.3.0.
# Provision only an authorized TV selected by ANDROID_SERIAL.
set -euo pipefail
set +x
app=dev.peabeeess.tv

case "${1:-}" in
    enable)
        adb shell -n run-as "$app" mkdir -p no_backup
        read -r -s -p 'GitHub fine-grained token (Contents read only): ' token
        printf '\n'
        if [[ ! "$token" =~ ^github_pat_[A-Za-z0-9_]+$ ]]; then
            echo "Expected a fine-grained GitHub token." >&2
            exit 1
        fi
        # Never include the token in arguments, shell history or the APK.
        printf '%s' "$token" | adb shell -T 'run-as dev.peabeeess.tv sh -c "umask 077 && cat > no_backup/github-token.tmp && mv no_backup/github-token.tmp no_backup/github-token"'
        unset token
        adb shell 'run-as dev.peabeeess.tv sh -c "test -s no_backup/github-token"'
        echo 'Access configured. Select Check for updates on the TV.'
        ;;
    disable)
        adb shell am force-stop "$app"
        adb shell run-as "$app" rm -f no_backup/github-token no_backup/github-token.tmp
        echo 'Removed the local token. You can also revoke it on GitHub.'
        ;;
    *)
        echo "Usage: $0 enable|disable" >&2
        exit 1
        ;;
esac
