MODPATH="${0%/*}"
. $MODPATH/common_func.sh

# --- integrityfateh7 bridge: keep the official PIF prebuilt reachable at its native path ---
# The official prebuilt Zygisk .so has /data/adb/modules/playintegrityfix/ hardcoded. Re-lay the
# dex there each boot so it survives a manager pruning the native dir. The fingerprint
# (custom.pif.prop/json) lives at this same native path, written by autopif. Idempotent.
PIF_NATIVE_DIR=/data/adb/modules/playintegrityfix
mkdir -p "$PIF_NATIVE_DIR"
[ -f "$MODPATH/pif_classes.dex" ] && cp -f "$MODPATH/pif_classes.dex" "$PIF_NATIVE_DIR/classes.dex"
# Drop any stale Cayan symlink from an older build so autopif's real file is used.
for FILE in custom.pif.prop custom.pif.json; do
    [ -L "$PIF_NATIVE_DIR/$FILE" ] && rm -f "$PIF_NATIVE_DIR/$FILE"
done

if [ -d "$MODPATH/zygisk" ]; then
    # Remove Play Services and Play Store from Magisk DenyList when set to Enforce in normal mode
    if magisk --denylist status; then
        magisk --denylist rm com.google.android.gms
        magisk --denylist rm com.android.vending
    fi
    # Run common tasks for installation and boot-time
    . $MODPATH/common_setup.sh
else
    # Add Play Services DroidGuard and Play Store processes to Magisk DenyList for better results in scripts-only mode
    magisk --denylist add com.google.android.gms com.google.android.gms.unstable
    magisk --denylist add com.android.vending
fi

# Conditional early sensitive properties

# Samsung
resetprop_if_diff ro.boot.warranty_bit 0
resetprop_if_diff ro.vendor.boot.warranty_bit 0
resetprop_if_diff ro.vendor.warranty_bit 0
resetprop_if_diff ro.warranty_bit 0

# Realme
resetprop_if_diff ro.boot.realmebootstate green

# OnePlus
resetprop_if_diff ro.is_ever_orange 0

# Microsoft
for PROP in $(resetprop | grep -oE 'ro.*.build.tags'); do
    resetprop_if_diff $PROP release-keys
done

# Other
for PROP in $(resetprop | grep -oE 'ro.*.build.type'); do
    resetprop_if_diff $PROP user
done
resetprop_if_diff ro.adb.secure 1
if ! $SKIPDELPROP; then
    delprop_if_exist ro.boot.verifiedbooterror
    delprop_if_exist ro.boot.verifyerrorpart
fi
resetprop_if_diff ro.boot.veritymode.managed yes
resetprop_if_diff ro.debuggable 0
resetprop_if_diff ro.force.debuggable 0
resetprop_if_diff ro.secure 1
