#!/usr/bin/env bash
# Starts a real Fabric server three times and fails if a world doesn't load:
#   1. the OLD jars create a world       (what players have now)
#   2. the NEW jars load that same world (updating on an existing world)
#   3. the NEW jars create a fresh world
# Usage: tools/server-check.sh <dir with old mod jars> <dir with new mod jars>
# Reads minecraft_version, loader_version and the Fabric API version from gradle.properties.
set -u
OLD=$(realpath "$1"); NEW=$(realpath "$2")
prop() { grep -E "^($1)=" gradle.properties | head -1 | cut -d= -f2 | tr -d '[:space:]'; }
MC=$(prop minecraft_version); LOADER=$(prop 'loader_version|fabric_loader_version')
FAPI=$(prop 'fabric_api_version|fabric_version')
INST=$(curl -sf https://meta.fabricmc.net/v2/versions/installer | jq -r '.[0].version')
SRV=$(mktemp -d)
cd "$SRV"
curl -sfL -o server.jar "https://meta.fabricmc.net/v2/versions/loader/$MC/$LOADER/$INST/server/jar" || { echo "no server jar for $MC/$LOADER"; exit 1; }
mkdir mods
curl -sfL -o mods/fabric-api.jar "https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/$FAPI/fabric-api-$FAPI.jar" || { echo "no Fabric API $FAPI"; exit 1; }
echo eula=true > eula.txt
start() { # $1 = jar dir, $2 = world name, $3 = label
	find mods -name '*.jar' ! -name fabric-api.jar -delete
	cp "$1"/*.jar mods/ 2>/dev/null || true
	printf 'online-mode=false\nlevel-seed=1\nlevel-name=%s\n' "$2" > server.properties
	rm -f logs/latest.log
	(for i in $(seq 1 300); do sleep 1; if grep -q 'Done (' logs/latest.log 2>/dev/null; then sleep 3; echo stop; break; fi
		if grep -qE 'Failed to load registries|Failed to start the minecraft server|Encountered an unexpected exception' logs/latest.log 2>/dev/null; then sleep 2; pkill -f 'server.jar nogui'; break; fi; done) \
		| timeout 420 java -Xmx3G -jar server.jar nogui > "console-$3.txt" 2>&1
	echo "===== $3: $(ls mods | tr '\n' ' ')"
	if grep -q 'Done (' "console-$3.txt"; then echo "OK: world loads"; return 0; fi
	echo "FAILED: the world does not load"
	grep -E 'ERROR|Exception|Caused by|Failed to parse|Unknown element' "console-$3.txt" | head -40
	return 1
}
fail=0
if ls "$OLD"/*.jar >/dev/null 2>&1; then start "$OLD" world old-jars-new-world || echo "(the old jars failed already; not counted)"; fi
start "$NEW" world new-jars-existing-world || fail=1
start "$NEW" fresh new-jars-fresh-world || fail=1
mkdir -p "$OLDPWD/server-check-logs" && cp console-*.txt "$OLDPWD/server-check-logs/" 2>/dev/null
exit $fail
