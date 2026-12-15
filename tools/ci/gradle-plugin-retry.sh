#!/usr/bin/env bash
# Runs ./gradlew with the arguments given, for CI's Gradle steps (ci.yml), and runs it again only when it failed to
# resolve a Gradle plugin. A job that starts without a Gradle cache downloads the plugins first, and Google's Maven
# repository sometimes fails to serve them to GitHub's runners for longer than Gradle's own retries wait
# (gradle.properties): twice, on main, for more than the 5 minutes three tries covered. Plugins resolve while the
# build is configured, before any task runs, so nothing was built or tested yet: it waits 1, 2, then 4 minutes, four
# tries in all. Before each wait it prints the HTTP status the repositories give for the plugin's marker, so a failure
# says what the server answered; after the first failure it also prints what Gradle itself was answered for the
# plugin, because the server has answered curl with 200 while Gradle still found nothing. Any other failure fails at
# once, as before.
set -uo pipefail

log=$(mktemp)
trap 'rm -f "$log"' EXIT

# The HTTP status Google's Maven repository and the Gradle plugin portal give for the plugin's marker POM; diagnosis
# only, so it never fails the step.
report_marker() {
    local id version path
    id=$(sed -n "s/.*Plugin \[id: '\([^']*\)', version: '\([^']*\)'.*/\1/p" "$log" | head -n 1)
    version=$(sed -n "s/.*Plugin \[id: '\([^']*\)', version: '\([^']*\)'.*/\2/p" "$log" | head -n 1)
    [ -n "$id" ] && [ -n "$version" ] || return 0
    path="${id//.//}/${id}.gradle.plugin/${version}/${id}.gradle.plugin-${version}.pom"
    for repo in https://dl.google.com/dl/android/maven2 https://plugins.gradle.org/m2; do
        echo "${repo}/${path}: HTTP $(curl -sS -o /dev/null -w '%{http_code}' --max-time 20 "${repo}/${path}" 2>&1)"
    done
}

# What Gradle's own requests for the plugin were answered: a dry run with --info, which still resolves the plugins,
# filtered to the repository lines. A repository with no line was not asked. Diagnosis only, so it never fails the
# step, and it runs once, after the first failure.
report_gradle_requests() {
    local diag
    diag=$(mktemp)
    ./gradlew "$@" --dry-run --info >"$diag" 2>&1
    echo "Gradle's requests for the plugin (dry run with --info, exit $?):"
    grep -E "Resource missing|Could not (GET|HEAD|resolve)|Received status code|Failed to get resource" \
        "$diag" | head -n 40
    rm -f "$diag"
}

first=1
for wait in 60 120 240 0; do
    ./gradlew "$@" 2>&1 | tee "$log"
    status=${PIPESTATUS[0]}
    if [ "$status" -eq 0 ] || ! grep -q "UnknownPluginException" "$log"; then
        exit "$status"
    fi
    report_marker
    if [ "$first" -eq 1 ]; then
        report_gradle_requests "$@"
        first=0
    fi
    if [ "$wait" -gt 0 ]; then
        echo "::warning::A Gradle plugin could not be resolved; trying again in ${wait} s."
        sleep "$wait"
    fi
done
echo "::error::A Gradle plugin could not be resolved after four tries."
exit "$status"
