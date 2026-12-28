#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

# Locate JDK 25 (required to execute Fabric Loom 1.20+ and MC 26.x; Java 17/21 targets compile via --release)
resolve_java_home() {
  if [[ -n "${JAVA_HOME_25_X64:-}" && -x "${JAVA_HOME_25_X64}/bin/java" ]]; then
    echo "$JAVA_HOME_25_X64"
    return 0
  fi
  if [[ -n "${JAVA_HOME:-}" && -x "${JAVA_HOME}/bin/java" ]]; then
    echo "$JAVA_HOME"
    return 0
  fi
  for candidate in \
    /usr/lib/jvm/java-25-* \
    /usr/lib/jvm/temurin-25-* \
    /usr/lib/jvm/jdk-25*; do
    if [[ -x "${candidate}/bin/java" ]]; then
      echo "$candidate"
      return 0
    fi
  done
  if command -v java >/dev/null 2>&1; then
    dirname "$(dirname "$(readlink -f "$(command -v java)")")"
    return 0
  fi
  return 1
}

JAVA_HOME_DIR="$(resolve_java_home || true)"
if [[ -z "${JAVA_HOME_DIR:-}" || ! -x "${JAVA_HOME_DIR}/bin/java" ]]; then
  echo "ERROR: JDK 25 not found. Set JAVA_HOME to a JDK 25 installation and re-run." >&2
  exit 1
fi

export JAVA_HOME="$JAVA_HOME_DIR"
export PATH="$JAVA_HOME/bin:$PATH"

MOD_VERSION="$(awk -F= '/^mod_version=/{print $2}' gradle.properties | tr -d '[:space:]')"
ARCHIVES_BASE="$(awk -F= '/^archives_base_name=/{print $2}' gradle.properties | tr -d '[:space:]')"

# Read version list from single source of truth: versions.json
mapfile -t ALL_VERSIONS < <(python3 -c '
import json
with open("versions.json", "r", encoding="utf-8") as f:
    data = json.load(f)
for v in data["versions"]:
    print(v["mc"])
')

TARGET_VERSIONS=()
if [[ $# -ge 1 ]]; then
  for arg in "$@"; do
    found=0
    for v in "${ALL_VERSIONS[@]}"; do
      if [[ "$v" == "$arg" ]]; then
        found=1
        break
      fi
    done
    if [[ "$found" -eq 0 ]]; then
      echo "ERROR: Unknown Minecraft version '$arg'. Configured versions: ${ALL_VERSIONS[*]}" >&2
      exit 1
    fi
    TARGET_VERSIONS+=("$arg")
  done
else
  TARGET_VERSIONS=("${ALL_VERSIONS[@]}")
fi

echo "=== LibreHaptics for Minecraft v${MOD_VERSION} Multi-Version Builder ==="
echo "JAVA_HOME : $JAVA_HOME"
echo "Versions  : ${TARGET_VERSIONS[*]}"
java -version 2>&1 | head -n 2
echo ""

GRADLE_TASKS=()
for mc in "${TARGET_VERSIONS[@]}"; do
  GRADLE_TASKS+=(":${mc}:test" ":${mc}:build")
done

./gradlew "${GRADLE_TASKS[@]}" --no-daemon

mkdir -p "$SCRIPT_DIR/dist"
if [[ $# -eq 0 ]]; then
  rm -f "$SCRIPT_DIR/dist/${ARCHIVES_BASE}-"*.jar "$SCRIPT_DIR/dist/${ARCHIVES_BASE}-"*.sha256
fi

echo ""
echo "=== Collecting & Verifying Remapped JAR Artifacts ==="
for mc in "${TARGET_VERSIONS[@]}"; do
  expected_name="${ARCHIVES_BASE}-${MOD_VERSION}+mc${mc}.jar"
  src_jar="$SCRIPT_DIR/versions/${mc}/build/libs/${expected_name}"
  if [[ ! -f "$src_jar" ]]; then
    echo "ERROR: Expected remapped JAR not found: $src_jar" >&2
    exit 1
  fi

  dst_jar="$SCRIPT_DIR/dist/${expected_name}"
  cp -f "$src_jar" "$dst_jar"
  (cd "$SCRIPT_DIR/dist" && sha256sum "$expected_name" > "${expected_name}.sha256")

  # Verify fabric.mod.json, mixins JSON, Java bytecode target, and cleanliness inside each JAR
  python3 - "$dst_jar" "$mc" "$MOD_VERSION" <<'PY'
import json, struct, sys, zipfile

jar_path, mc, mod_version = sys.argv[1], sys.argv[2], sys.argv[3]
with open("versions.json", "r", encoding="utf-8") as f:
    vmap = {v["mc"]: v for v in json.load(f)["versions"]}
cfg = vmap[mc]
expected_full_ver = f"{mod_version}+mc{mc}"
expected_java = int(cfg["java"])
expected_major = 44 + expected_java  # Java 17 -> 61, Java 21 -> 65

with zipfile.ZipFile(jar_path, "r") as zf:
    names = zf.namelist()

    # 1. fabric.mod.json
    fmj = json.loads(zf.read("fabric.mod.json").decode("utf-8"))
    assert fmj["id"] == "librehaptics_minecraft", f"Bad mod id: {fmj['id']}"
    assert fmj["name"] == "LibreHaptics for Minecraft", f"Bad mod name: {fmj['name']}"
    assert fmj["version"] == expected_full_ver, f"Bad version: {fmj['version']} != {expected_full_ver}"
    assert fmj["depends"]["minecraft"] == cfg["minecraftDependency"], f"Bad mc dep: {fmj['depends']['minecraft']}"
    assert fmj["depends"]["java"] == f">={expected_java}", f"Bad java dep: {fmj['depends']['java']}"
    assert fmj["mixins"] == ["librehaptics-minecraft.mixins.json"], f"Bad mixins: {fmj['mixins']}"

    # 2. mixins json
    mx = json.loads(zf.read("librehaptics-minecraft.mixins.json").decode("utf-8"))
    assert mx["package"] == "org.librehaptics.minecraft.mixin", f"Bad mixin package: {mx['package']}"
    assert mx["compatibilityLevel"] == f"JAVA_{expected_java}", f"Bad mixin compat: {mx['compatibilityLevel']}"

    # 3. Bytecode classfile major version
    pkt_bytes = zf.read("org/librehaptics/minecraft/protocol/LHEventPacket.class")
    magic, minor, major = struct.unpack(">IHH", pkt_bytes[:8])
    assert magic == 0xCAFEBABE, "Invalid class file magic"
    assert major == expected_major, f"Expected bytecode major {expected_major} (Java {expected_java}), got {major}"

    # 4. No test classes or shaded dependencies
    forbidden = [n for n in names if (
        n.endswith("Test.class")
        or "SmokeCli" in n
        or n.startswith("org/junit/")
        or n.startswith("com/google/")
    )]
    assert not forbidden, f"Forbidden entries inside JAR: {forbidden[:5]}"

print(f"  [OK] {jar_path.split('/')[-1]} | mc={mc} | java>={expected_java} (bytecode {expected_major}) | {len(names)} entries")
PY
done

echo ""
echo "=== BUILD SUCCESS ==="
ls -lh "$SCRIPT_DIR/dist/${ARCHIVES_BASE}-"*
