#!/usr/bin/env bash
# Release gate for Kottie 3.0.1
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

echo "==> Layout"
bash scripts/verify-layout.sh

echo "==> Adapter → core dependency"
for mod in kottie-adapter-paper kottie-adapter-velocity; do
  grep -q 'project(":kottie-core")' "$mod/build.gradle.kts" \
    || { echo "FAIL: $mod missing :kottie-core"; exit 1; }
  echo "  ok $mod depends on kottie-core"
done

echo "==> Version"
ver=$(grep -E '^\s*version\s*=' build.gradle.kts | head -1 | sed 's/.*"\([^"]*\)".*/\1/')
echo "  version=$ver"
test "$ver" = "3.0.1"

echo "==> Wrapper"
test -x gradlew || chmod +x gradlew

echo "==> Build + test"
./gradlew clean assemble :kottie-testkit:test --no-daemon \
  -Dorg.gradle.jvmargs="-Xmx2g -XX:MaxMetaspaceSize=512m"

echo "==> Publish library modules to Maven Local"
./gradlew publishToMavenLocal --no-daemon \
  -Dorg.gradle.jvmargs="-Xmx2g -XX:MaxMetaspaceSize=512m"

echo "==> Required docs"
for f in README.md \
  docs/CHANGELOG.md \
  docs/INDEX.md \
  docs/migration-guide.md \
  docs/publishing.md \
  docs/releases/3.0.1.md
do
  test -f "$f" && echo "  ok $f"
done

if grep -q 'github.com/example/kottie' build.gradle.kts; then
  echo "FAIL: placeholder POM URL still present"
  exit 1
fi

echo "==> Sample coordinates"
echo "  io.kottie:kottie-api:$ver"

echo "==> Release check passed"
