#!/bin/sh
# Build the ThemeFix LSPosed module APK.
#
#  - javac/d8 run on openjdk11 (its JIT works under the PRoot sandbox kernel).
#  - The Xposed API classes under src/de/robv are compile-time stubs. classes.dex
#    holds the module's own classes only; LSPosed supplies the real
#    implementations at runtime.
#  - aapt2 runs under qemu-x86_64 with a Debian glibc shim (the build-tools
#    binary is x86-64 ELF, the sandbox is aarch64). It compiles the resource
#    table that declares the recommended xposedscope.
set -e

# 脚本所在目录；TOOLS 可用环境变量覆盖
W=$(cd "$(dirname "$0")" && pwd)
T=${TOOLS:-$(dirname "$W")/tools}
BT=$T/android-14
PJ=$T/android-35/android.jar
JH=/usr/lib/jvm/java-11-openjdk/bin
GLIBC_ROOT=/tmp/glibc/x86root

# aapt2 is an x86-64 ELF; run it under qemu with a Debian glibc shim.
aapt2() {
    qemu-x86_64 -L "$GLIBC_ROOT" "$BT/aapt2" "$@"
}

rm -rf "$W/build/classes" "$W/build/dexout" "$W/build/res" "$W/out"
mkdir -p "$W/build/classes" "$W/build/dexout" "$W/build/res" "$W/out"

echo "=== 1. javac (jdk11) ==="
"$JH"/javac -nowarn -source 8 -target 8 \
    -bootclasspath "$PJ" \
    -cp "$PJ" \
    -d "$W/build/classes" \
    $(find "$W/src" -name '*.java') 2>&1 | grep -v 'bootstrap class path' || true

ls "$W/build/classes/com/x8u/themefix/" || { echo "COMPILE FAILED"; exit 1; }

echo "=== 2. split stubs out of the class output ==="
# Stubs -> stub.jar (compile-time dependency)
(cd "$W/build/classes" && "$JH"/jar cf "$W/build/xposed-stub.jar" de)
# Module classes -> separate dir for d8
mkdir -p "$W/build/modclasses"
cp -r "$W/build/classes/com" "$W/build/modclasses/"
rm -rf "$W/build/classes/de"
find "$W/build/modclasses" -name '*.class' | sed 's/^/  /'

echo "=== 3. d8 (module classes only) ==="
"$JH"/java -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 \
    --min-api 21 --output "$W/build/dexout" \
    $(find "$W/build/modclasses" -name '*.class') 2>&1 | tail -5
ls -la "$W/build/dexout/classes.dex" || { echo "D8 FAILED"; exit 1; }

echo "=== 4. verify dex contents ==="
W="$W" python3 - <<'PY'
import logging, os; logging.disable(logging.CRITICAL)
from androguard.core.dex import DEX
W = os.environ['W']
d = DEX(open(os.path.join(W, 'build', 'dexout', 'classes.dex'),'rb').read())
names = [c.get_name() for c in d.get_classes()]
print('  classes in dex:', names)
stub = [n for n in names if n.startswith('Lde/robv/')]
assert not stub, 'stub classes in dex: %s' % stub
assert 'Lcom/x8u/themefix/ThemeFix;' in names, 'ThemeFix missing'
print('  OK: module classes only, ThemeFix present')
PY

echo "=== 5. compile resources + link manifest (aapt2 under qemu) ==="
aapt2 compile --dir "$W/res" -o "$W/build/res.zip"
aapt2 link \
    -o "$W/build/base-res.apk" \
    -I "$PJ" \
    --manifest "$W/AndroidManifest.xml" \
    --min-sdk-version 21 \
    --target-sdk-version 34 \
    --auto-add-overlay \
    "$W/build/res.zip" 2>&1 | tail -5
ls -la "$W/build/base-res.apk" || { echo "AAPT2 FAILED"; exit 1; }

echo "=== 6. package apk ==="
cp "$W/build/base-res.apk" "$W/out/ThemeFix.apk"
mkdir -p "$W/build/stage/assets"
cp "$W/build/dexout/classes.dex" "$W/build/stage/"
cp "$W/assets/xposed_init" "$W/build/stage/assets/"
(cd "$W/build/stage" && zip -q -X "$W/out/ThemeFix.apk" classes.dex assets/xposed_init)

echo "=== 7. verify manifest ==="
W="$W" python3 - <<'PY'
import logging, os; logging.disable(logging.CRITICAL)
import zipfile
from androguard.core.axml import AXMLPrinter
W = os.environ['W']
z = zipfile.ZipFile(os.path.join(W, 'out', 'ThemeFix.apk'))
print('  entries:', z.namelist())
x = AXMLPrinter(z.read('AndroidManifest.xml')).get_xml_obj()
def dump(e, i=0):
    print('  ' + ' '*i + e.tag.split('}')[-1],
          {k.split('}')[-1]: v for k, v in e.attrib.items()})
    for c in e:
        dump(c, i+2)
dump(x)
PY

echo
echo "BUILD OK -> $W/out/ThemeFix.apk"
