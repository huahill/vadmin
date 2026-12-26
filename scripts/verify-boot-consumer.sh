#!/usr/bin/env bash
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
repo="${1:?Usage: verify-boot-consumer.sh <isolated-repository> <build|boot-version>}"
target="${2:?Specify build or a Spring Boot version}"
mkdir -p "$repo"
repo="$(cd "$repo" && pwd)"
# Only use the user's cache as a fallback. Never install snapshots into it.
maven=("$root/mvnw" -B -ntp "-Dmaven.repo.local=$repo" "-Dmaven.repo.local.tail=$HOME/.m2/repository")

if [[ "$target" == build ]]; then
    cd "$root"
    "${maven[@]}" -pl flowkit-runtime/flowkit-spring/flowkit-admin-spring-boot-starter,flowkit-bom -am \
        -DskipTests -Dmaven.javadoc.skip=true install
    exit
fi

version="$(sed -n 's@^[[:space:]]*<version>\([^<]*\)</version>.*@\1@p' "$root/pom.xml" | head -n 1)"
group="$repo/io/github/huahill"
for name in flowkit-bom flowkit-admin-spring-boot-starter; do
    if [[ ! -f "$group/$name/$version/$name-$version.pom" ]]; then
        echo "Missing staged $name $version. Run the build step first." >&2
        exit 1
    fi
done

# Run outside the reactor so Maven cannot substitute project output directories.
app="$(mktemp -d)"
trap 'rm -rf "$app"' EXIT
cd "$app"
reference="$root/flowkit-reference-app/src"
tests=src/test/java/io/github/huahill/flowkit/app
mkdir -p "$tests" src/main/frontend
cp "$root/scripts/boot-consumer/pom.xml" .
cp -R "$reference/main/java" "$reference/main/resources" src/main/
cp "$reference/main/frontend/index.html" src/main/frontend/
cp -R "$reference/test/resources" src/test/
cp "$reference/test/java/io/github/huahill/flowkit/app/ApplicationContextIT.java" \
    "$root/scripts/boot-consumer/ConsumerVersionTest.java" "$tests/"
"${maven[@]}" "-Dconsumer.boot.version=$target" "-Dconsumer.flowkit.version=$version" test
