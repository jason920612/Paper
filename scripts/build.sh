#!/usr/bin/env bash

(
set -e
basedir="$(cd "$1" && pwd -P)"
gitcmd="git -c commit.gpgsign=false"
mvn_cmd=("${MVN_CMD:-mvn}")
if command -v cmd.exe >/dev/null 2>&1 && command -v mvn.cmd >/dev/null 2>&1; then
    mvn_cmd=(cmd.exe /c mvn)
fi

($gitcmd submodule update --init && ./scripts/remap.sh "$basedir" && ./scripts/decompile.sh "$basedir" && ./scripts/init.sh "$basedir" && ./scripts/applyPatches.sh "$basedir") || (
    echo "Failed to build Paper"
    exit 1
) || exit 1
if [ "$2" == "--jar" ]; then
    "${mvn_cmd[@]}" clean install && ./scripts/paperclip.sh "$basedir"
fi
) || exit 1
