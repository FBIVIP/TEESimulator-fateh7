MODPATH="${0%/*}"
. $MODPATH/common_func.sh

# --- integritynex bridge: keep the official PIF prebuilt reachable at its native path ---
# The official prebuilt Zygisk .so has /data/adb/modules/playintegrityfix/ hardcoded. Re-lay the
# dex there each boot and (re)point custom.pif.prop/json at the Cayan store, which is the single
# source of truth autopif writes to. Idempotent; survives a manager pruning the native dir.
PIF_NATIVE_DIR=/data/adb/modules/playintegrityfix
PIF_CAYAN_DIR=/data/vendor_de/999/fpdata/Cayan
mkdir -p "$PIF_NATIVE_DIR" "$PIF_CAYAN_DIR"
[ -f "$MODPATH/pif_classes.dex" ] && cp -f "$MODPATH/pif_classes.dex" "$PIF_NATIVE_DIR/classes.dex"
for FILE in custom.pif.prop custom.pif.json; do
    if [ ! -L "$PIF_NATIVE_DIR/$FILE" ]; then
        rm -f "$PIF_NATIVE_DIR/$FILE"
        ln -sf "$PIF_CAYAN_DIR/$FILE" "$PIF_NATIVE_DIR/$FILE"
    fi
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
