#!/usr/bin/env bash

(
set -e
PS1="$"
basedir="$(cd "$1" && pwd -P)"
workdir="$basedir/work"
minecraftversion=$(cat "$workdir/BuildData/info.json"  | grep minecraftVersion | cut -d '"' -f 4)
windows="$([[ "$OSTYPE" == "cygwin" || "$OSTYPE" == "msys" ]] && echo "true" || echo "false")"
decompiledir="$workdir/Minecraft/$minecraftversion"
classdir="$decompiledir/classes"
java_cmd="${JAVA_CMD:-java}"
if ! command -v "$java_cmd" >/dev/null 2>&1 && command -v java.exe >/dev/null 2>&1; then
    java_cmd="java.exe"
fi
jar_cmd="${JAR_CMD:-jar}"
if ! command -v "$jar_cmd" >/dev/null 2>&1 && command -v jar.exe >/dev/null 2>&1; then
    jar_cmd="jar.exe"
fi
java_path() {
    if [ "$java_cmd" = "java.exe" ] && command -v wslpath >/dev/null 2>&1; then
        wslpath -w "$1"
    else
        printf '%s\n' "$1"
    fi
}
echo "Extracting NMS classes..."
if [ ! -d "$classdir" ]; then
    mkdir -p "$classdir"
    if [ "$jar_cmd" = "jar.exe" ] && command -v cmd.exe >/dev/null 2>&1 && command -v wslpath >/dev/null 2>&1; then
        cmd.exe /c "cd /d $(wslpath -w "$classdir") && jar xf $(wslpath -w "$decompiledir/$minecraftversion-mapped.jar") net/minecraft/server"
    else
        cd "$classdir"
        "$jar_cmd" xf "$decompiledir/$minecraftversion-mapped.jar" net/minecraft/server
    fi
    if [ "$?" != "0" ]; then
        cd "$basedir"
        echo "Failed to extract NMS classes."
        exit 1
    fi
fi

echo "Decompiling classes..."
if [ ! -d "$decompiledir/net/minecraft/server" ]; then
    cd "$basedir"
    "$java_cmd" -jar "$(java_path "$workdir/BuildData/bin/fernflower.jar")" -dgs=1 -hdc=0 -asc=1 -udv=0 "$(java_path "$classdir")" "$(java_path "$decompiledir")"
    if [ "$?" != "0" ]; then
        echo "Failed to decompile classes."
        exit 1
    fi
fi

# set a symlink to current
currentlink="$workdir/Minecraft/current"
if ([ ! -e "$currentlink" ] || [ -L "$currentlink" ]) && [ "$windows" == "false" ]; then
	set +e
	echo "Pointing $currentlink to $minecraftversion"
	rm -rf "$currentlink" || true
	ln -sfn "$minecraftversion" "$currentlink" || echo "Failed to set current symlink"
fi

)
