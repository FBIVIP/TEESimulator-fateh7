# shellcheck disable=SC2034
SKIPUNZIP=1
MIN_SDK=29
CONFIG_DIR=/data/misc/the_next_xx

# --- Installation Context Check ---
if [ "$BOOTMODE" != true ]; then
  ui_print "! Please install in Magisk Manager or KernelSU Manager"
  abort "! Install from recovery is NOT supported"
fi

if [ "$KSU" = true ] && [ "$KSU_VER_CODE" -lt 10670 ]; then
  abort "! Please update your KernelSU and KernelSU Manager"
fi

# --- Version Info ---
VERSION=$(grep_prop version "${TMPDIR}/module.prop")
ui_print "- Installing TEESimulator-RS $VERSION"
ui_print ""

# --- Architecture Handling ---
case "$ARCH" in
  arm64) ABI_DIR="arm64-v8a" ;;
  arm)   ABI_DIR="armeabi-v7a" ;;
  x64)   ABI_DIR="x86_64" ;;
  x86)   ABI_DIR="x86" ;;
  *)     abort "! Unsupported architecture: $ARCH" ;;
esac

ui_print "- Device platform: $ARCH"
ui_print "- Using ABI dir: $ABI_DIR"

# --- SDK Check ---
if [ "$API" -lt "$MIN_SDK" ]; then
  abort "! Unsupported SDK: $API. Minimum required is $MIN_SDK"
else
  ui_print "- Device SDK: $API"
fi
ui_print ""

# --- Helper to install files ---
install_file() {
  if ! unzip -qqjo "$ZIPFILE" "$1" -d "$2"; then
    abort "! Failed to extract $1"
  fi
  ui_print "- Extracted $1"
}

# --- Installation ---
ui_print "- Extracting module files"
for file in customize.sh module.prop service.sh sepolicy.rule daemon action.sh action_i18n.sh uninstall.sh; do
  install_file "$file" "$MODPATH"
done

# Handle service.apk or classes.dex
if unzip -l "$ZIPFILE" | grep -q "service.apk"; then
  install_file "service.apk" "$MODPATH"
elif unzip -l "$ZIPFILE" | grep -q "classes.dex"; then
  install_file "classes.dex" "$MODPATH"
else
  abort "! Neither service.apk nor classes.dex found"
fi

chmod 755 "$MODPATH/daemon"
ui_print ""

ui_print "- Extracting $ARCH libraries"
install_file "lib/$ABI_DIR/libTEESimulator.so" "$MODPATH"
install_file "lib/$ABI_DIR/libinject.so" "$MODPATH"
install_file "lib/$ABI_DIR/libsupervisor.so" "$MODPATH"
install_file "lib/$ABI_DIR/libcertgen.so" "$MODPATH"
ui_print ""

mv "$MODPATH/libinject.so" "$MODPATH/inject"
mv "$MODPATH/libsupervisor.so" "$MODPATH/supervisor"
chmod 755 "$MODPATH/inject"
chmod 755 "$MODPATH/supervisor"

# Debug builds carry diag.sh (the diagnostic plane); release builds do not. Extract it when
# present; otherwise sweep any external-storage diagnostics a prior debug install left behind,
# since the release keystore domain has no grant to remove them itself.
# Detect presence by the extracted FILE, not unzip's exit code: the busybox/toybox unzip in
# the install environment exits 0 even when the entry is absent, so the sweep never ran.
unzip -qqjo "$ZIPFILE" "diag.sh" -d "$MODPATH" 2>/dev/null
if [ -f "$MODPATH/diag.sh" ]; then
  chmod 644 "$MODPATH/diag.sh"
  ui_print "- Debug diagnostic plane enabled"
else
  rm -rf /data/media/0/TEESimulator /data/local/tmp/teesim
  ui_print "- Release build: swept stale diagnostics"
fi

# --- Configuration Files ---
if [ ! -d "$CONFIG_DIR" ]; then
  ui_print "- Creating configuration directory"
  mkdir -p "$CONFIG_DIR"
fi

if [ ! -f "$CONFIG_DIR/keybox.xml" ]; then
  ui_print "- Adding AOSP software keybox"
  install_file "keybox.xml" "$CONFIG_DIR"
fi

if [ ! -f "$CONFIG_DIR/target.txt" ]; then
  ui_print "- Adding default target scope"
  install_file "target.txt" "$CONFIG_DIR"
fi

if [ ! -f "$CONFIG_DIR/security_patch.txt" ]; then
  ui_print "- Adding default security patch config (mirror device props)"
  printf '%s\n' \
    '# TEESimulator default: mirror live device props.' \
    '# system=prop reads ro.build.version.security_patch at cert-gen time;' \
    '# boot and vendor are auto-forced to prop too (ConfigurationManager.kt:253-256).' \
    '# Override with explicit YYYY-MM-DD dates if you want active spoofing.' \
    'system=prop' > "$CONFIG_DIR/security_patch.txt"
  chmod 644 "$CONFIG_DIR/security_patch.txt"
fi

rm -f "$CONFIG_DIR/tee_status.txt"

if [ ! -f "$CONFIG_DIR/hbk" ]; then
  ui_print "- Generating device-unique hardware-bound key seed"
  head -c 32 /dev/random > "$CONFIG_DIR/hbk"
fi

# ============================================================================
# PlayIntegrityFork payload (integritynex merge, OFFICIAL prebuilt v19)
# ----------------------------------------------------------------------------
# We ship the official PlayIntegrityFork v19 prebuilt binaries UNCHANGED. Their
# compiled Zygisk library has the path /data/adb/modules/playintegrityfix/
# hardcoded for its dex and config and that cannot be changed inside a prebuilt
# .so. To keep the addon original AND keep custom.pif.prop living in the Cayan
# store, we lay the official classes.dex at the native path the .so reads, and
# symlink the native custom.pif.prop/json onto the Cayan files autopif writes.
# The Zygisk libraries themselves load from THIS module's own zygisk/ dir.
# ============================================================================
ui_print ""
ui_print "- Installing PlayIntegrityFork payload (official v19)"

PIF_CAYAN_DIR=/data/vendor_de/999/fpdata/Cayan
PIF_NATIVE_DIR=/data/adb/modules/playintegrityfix

# PIF helper scripts and assets (run from THIS module dir via $MODPATH)
for file in common_func.sh common_setup.sh post-fs-data.sh pif-service.sh \
            autopif4.sh migrate.sh killpi.sh app_replace_list.txt example.pif.prop; do
  unzip -qqjo "$ZIPFILE" "$file" -d "$MODPATH" 2>/dev/null
  [ -f "$MODPATH/$file" ] && ui_print "- Extracted $file"
done

# Official Zygisk libraries -> auto-loaded from this module's own zygisk/ dir.
unzip -qqo "$ZIPFILE" "zygisk/*" -d "$MODPATH" 2>/dev/null
if [ -d "$MODPATH/zygisk" ]; then
  ui_print "- Extracted Zygisk libraries"
else
  ui_print "! Zygisk libraries missing; device spoofing will be inactive"
fi

# Official injected dex: keep a master copy in the module, then lay it at the
# native path the prebuilt .so reads (companion runs as root, reads it directly).
install_file "pif_classes.dex" "$MODPATH"
mkdir -p "$PIF_NATIVE_DIR"
cp -f "$MODPATH/pif_classes.dex" "$PIF_NATIVE_DIR/classes.dex"
chmod 644 "$PIF_NATIVE_DIR/classes.dex"
ui_print "- Laid official classes.dex at $PIF_NATIVE_DIR"

# Cayan is the single source of truth for the fingerprint. Migrate any prior
# config into Cayan, then symlink the native paths (which the prebuilt .so reads)
# onto Cayan so custom.pif.prop physically stays in the Cayan store.
mkdir -p "$PIF_CAYAN_DIR"
for FILE in custom.pif.prop custom.pif.json; do
  if [ ! -e "$PIF_CAYAN_DIR/$FILE" ] && [ -f "$PIF_NATIVE_DIR/$FILE" ] && [ ! -L "$PIF_NATIVE_DIR/$FILE" ]; then
    ui_print "- Migrating $FILE to Cayan store"
    cp -af "$PIF_NATIVE_DIR/$FILE" "$PIF_CAYAN_DIR/$FILE"
  fi
done
for FILE in custom.pif.prop custom.pif.json; do
  rm -f "$PIF_NATIVE_DIR/$FILE"
  ln -sf "$PIF_CAYAN_DIR/$FILE" "$PIF_NATIVE_DIR/$FILE"
done
ui_print "- Bridged custom.pif.prop/json -> Cayan store"

# Run PIF common install/boot tasks (conflicting-module cleanup, ROM-app hiding) when Zygisk
# components are present.
if [ -d "$MODPATH/zygisk" ] && [ -f "$MODPATH/common_func.sh" ] && [ -f "$MODPATH/common_setup.sh" ]; then
  . "$MODPATH/common_func.sh"
  . "$MODPATH/common_setup.sh"
fi

# NOTE: do NOT set_perm_recursive here — RS already chmod 755'd daemon/inject/supervisor above,
# and a blanket 0644 would strip their execute bit and break the module. The root manager applies
# default perms; the Zygisk libraries and dex are read by the loader/companion, not executed.
ui_print ""
ui_print "- integritynex (TEESimulator-RS + PlayIntegrityFork) installed"
