#!/usr/bin/env bash

(
set -e
PS1="$"
basedir="$(cd "$1" && pwd -P)"
workdir="$basedir/work"
minecraftversion=$(cat "${workdir}/BuildData/info.json" | grep minecraftVersion | cut -d '"' -f 4)
minecrafthash=$(cat "${workdir}/BuildData/info.json" | grep minecraftHash | cut -d '"' -f 4)
serverurl=$(cat "${workdir}/BuildData/info.json" | grep serverUrl | cut -d '"' -f 4)
accesstransforms="$workdir/BuildData/mappings/"$(cat "${workdir}/BuildData/info.json" | grep accessTransforms | cut -d '"' -f 4)
classmappings="$workdir/BuildData/mappings/"$(cat "${workdir}/BuildData/info.json" | grep classMappings | cut -d '"' -f 4)
membermappings="$workdir/BuildData/mappings/"$(cat "${workdir}/BuildData/info.json" | grep memberMappings | cut -d '"' -f 4)
packagemappings="$workdir/BuildData/mappings/"$(cat "${workdir}/BuildData/info.json" | grep packageMappings | cut -d '"' -f 4)
jarpath="$workdir/Minecraft/$minecraftversion/$minecraftversion"
java_cmd="${JAVA_CMD:-java}"
if ! command -v "$java_cmd" >/dev/null 2>&1 && command -v java.exe >/dev/null 2>&1; then
    java_cmd="java.exe"
fi
java_path() {
    if [ "$java_cmd" = "java.exe" ] && command -v wslpath >/dev/null 2>&1; then
        wslpath -w "$1"
    else
        printf '%s\n' "$1"
    fi
}
mvn_cmd=("${MVN_CMD:-mvn}")
if command -v cmd.exe >/dev/null 2>&1 && command -v mvn.cmd >/dev/null 2>&1; then
    mvn_cmd=(cmd.exe /c mvn)
fi

echo "Downloading unmapped vanilla jar..."
if [ ! -f  "$jarpath.jar" ]; then
    mkdir -p "$workdir/Minecraft/$minecraftversion"
    curl -s -o "$jarpath.jar" "$serverurl"
    if [ "$?" != "0" ]; then
        echo "Failed to download the vanilla server jar. Check connectivity or try again later."
        exit 1
    fi
fi

# OS X & FreeBSD don't have md5sum, just md5 -r
command -v md5sum >/dev/null 2>&1 || {
    command -v md5 >/dev/null 2>&1 && {
        shopt -s expand_aliases
        alias md5sum='md5 -r'
        echo "md5sum command not found, using an alias instead"
    } || {
        echo >&2 "No md5sum or md5 command found"
        exit 1
    }
}

checksum=$(md5sum "$jarpath.jar" | cut -d ' ' -f 1)
if [ "$checksum" != "$minecrafthash" ]; then
    echo "The MD5 checksum of the downloaded server jar does not match the BuildData hash."
    exit 1
fi

echo "Applying class mappings..."
if [ ! -f "$jarpath-cl.jar" ]; then
    "$java_cmd" -jar "$(java_path "$workdir/BuildData/bin/SpecialSource-2.jar")" map -i "$(java_path "$jarpath.jar")" -m "$(java_path "$classmappings")" -o "$(java_path "$jarpath-cl.jar")" 1>/dev/null
    if [ "$?" != "0" ]; then
        echo "Failed to apply class mappings."
        exit 1
    fi
fi

echo "Applying member mappings..."
if [ ! -f "$jarpath-m.jar" ]; then
    "$java_cmd" -jar "$(java_path "$workdir/BuildData/bin/SpecialSource-2.jar")" map -i "$(java_path "$jarpath-cl.jar")" -m "$(java_path "$membermappings")" -o "$(java_path "$jarpath-m.jar")" 1>/dev/null
    if [ "$?" != "0" ]; then
        echo "Failed to apply member mappings."
        exit 1
    fi
fi

echo "Creating remapped jar..."
if [ ! -f "$jarpath-mapped.jar" ]; then
    "$java_cmd" -jar "$(java_path "$workdir/BuildData/bin/SpecialSource.jar")" --kill-lvt -i "$(java_path "$jarpath-m.jar")" --access-transformer "$(java_path "$accesstransforms")" -m "$(java_path "$packagemappings")" -o "$(java_path "$jarpath-mapped.jar")" 1>/dev/null
    if [ "$?" != "0" ]; then
        echo "Failed to create remapped jar."
        exit 1
    fi
fi

echo "Installing remapped jar..."
cd "$workdir/CraftBukkit" # Need to be in a directory with a valid POM at the time of install.
"${mvn_cmd[@]}" install:install-file -q -Dfile="$(java_path "$jarpath-mapped.jar")" -Dpackaging=jar -DgroupId=org.spigotmc -DartifactId=minecraft-server -Dversion="$minecraftversion-SNAPSHOT"
if [ "$?" != "0" ]; then
    echo "Failed to install remapped jar."
    exit 1
fi
)
