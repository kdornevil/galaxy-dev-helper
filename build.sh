#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
umask 077

sdk="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
tools="$sdk/build-tools/37.0.0"
platform="$sdk/platforms/android-37.0/android.jar"
local_dir="$PWD/.local"
mkdir -p "$local_dir" "$PWD/build"
build="$(mktemp -d "$PWD/build/assemble.XXXXXXXX")"
trap 'rm -rf -- "$build"' EXIT
mkdir -p "$build"/{gen,classes,dex,res/values,res/xml}

python3 - "$local_dir" "$build" "${1:?Pass the receiver URL, including /adb-port}" <<'PY'
import ipaddress
import secrets
import sys
from pathlib import Path
from urllib.parse import urlsplit
from xml.etree import ElementTree as ET

local_dir, build = map(Path, sys.argv[1:3])
url = urlsplit(sys.argv[3])
try:
    valid = (url.scheme == "http" and url.path == "/adb-port" and url.port
             and not (url.username or url.password or url.query or url.fragment)
             and ipaddress.IPv4Address(url.hostname) in ipaddress.IPv4Network("100.64.0.0/10"))
except ValueError:
    valid = False
if not valid:
    sys.exit("Use http://<Tailscale IPv4>:<port>/adb-port")

token_file = local_dir / "receiver-token"
try:
    with token_file.open("x") as file:
        file.write(secrets.token_urlsafe(32) + "\n")
except FileExistsError:
    pass

strings = ET.Element("resources")
ET.SubElement(strings, "string", name="receiver_url").text = url.geturl()
ET.SubElement(strings, "string", name="receiver_token").text = token_file.read_text().strip()
ET.ElementTree(strings).write(build / "res/values/receiver.xml", encoding="utf-8")
security = ET.Element("network-security-config")
ET.SubElement(security, "base-config", cleartextTrafficPermitted="false")
receiver = ET.SubElement(security, "domain-config", cleartextTrafficPermitted="true")
ET.SubElement(receiver, "domain").text = url.hostname
ET.ElementTree(security).write(build / "res/xml/network_security_config.xml", encoding="utf-8")
PY

if [[ ! -f "$local_dir/debug.p12" ]]; then
    keytool -genkeypair -keyalg RSA -keysize 2048 -validity 3650 -storetype PKCS12 \
        -keystore "$local_dir/debug.p12" -storepass android -alias galaxy-helper \
        -dname 'CN=Galaxy Dev Helper Test'
fi

"$tools/aapt2" compile --dir res -o "$build/app-res.zip"
"$tools/aapt2" compile --dir "$build/res" -o "$build/local-res.zip"
"$tools/aapt2" link -I "$platform" --manifest AndroidManifest.xml --java "$build/gen" \
    -o "$build/resources.apk" "$build/app-res.zip" "$build/local-res.zip"
javac --release 17 -classpath "$platform" -d "$build/classes" \
    "$build"/gen/dev/ked/galaxyhelper/R.java src/dev/ked/galaxyhelper/*.java
jar --create --file "$build/classes.jar" -C "$build/classes" .
"$tools/d8" --lib "$platform" --min-api 34 --output "$build/dex" "$build/classes.jar"
zip -jq "$build/resources.apk" "$build/dex/classes.dex"
"$tools/zipalign" -f 4 "$build/resources.apk" "$build/aligned.apk"
"$tools/apksigner" sign --ks "$local_dir/debug.p12" --ks-pass pass:android \
    --out "$build/galaxy-dev-helper.apk" "$build/aligned.apk"
mv -f "$build/galaxy-dev-helper.apk" build/galaxy-dev-helper.apk
