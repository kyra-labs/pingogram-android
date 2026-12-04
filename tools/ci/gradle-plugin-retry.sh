#!/usr/bin/env bash
# Runs ./gradlew with the arguments given, for CI's Gradle steps (ci.yml), and runs it again only when it failed to
# resolve a Gradle plugin. A job that starts without a Gradle cache downloads the plugins first, and Google's Maven
# repository sometimes fails to serve them to GitHub's runners for longer than Gradle's own retries wait
# (gradle.properties). Plugins resolve while the build is configured, before any task runs, so nothing was built or
# tested yet: it waits 30 s, then 60 s, three tries in all. Any other failure fails at once, as before.
set -uo pipefail

log=$(mktemp)
trap 'rm -f "$log"' EXIT
for wait in 30 60 0; do
    ./gradlew "$@" 2>&1 | tee "$log"
    status=${PIPESTATUS[0]}
    if [ "$status" -eq 0 ] || ! grep -q "UnknownPluginException" "$log"; then
        exit "$status"
    fi
    if [ "$wait" -gt 0 ]; then
        echo "::warning::A Gradle plugin could not be resolved; trying again in ${wait} s."
        sleep "$wait"
    fi
done
echo "::error::A Gradle plugin could not be resolved after three tries."
exit "$status"
