#!/system/bin/sh
MODDIR=${0%/*}
CONFIG_DIR=/data/misc/the_next_xx

. "$MODDIR/action_i18n.sh"

# ensure not running in busybox ash standalone shell (needed for autopif4.sh)
if [ -n "$ASH_STANDALONE" ]; then
    set +o standalone
    unset ASH_STANDALONE
fi

confirm() {
    # Sample getevent in 1s bursts; a piped stream block-buffers and misses
    # a single key-press before the timeout.
    deadline=$(( $(date +%s) + 10 ))
    while [ "$(date +%s)" -lt "$deadline" ]; do
        events=$(/system/bin/timeout 1 /system/bin/getevent -l 2>/dev/null)
        case "$events" in
            *KEY_VOLUMEUP*)   return 0 ;;
            *KEY_VOLUMEDOWN*) return 1 ;;
        esac
    done
    return 1
}

# ============================================================================
# IntegrityNex action menu
# ----------------------------------------------------------------------------
# One action button serves two merged modules. The primary tap runs PIF's
# autopif, which fetches a fresh Pixel Beta fingerprint and writes it to PIF's
# native path (/data/adb/modules/playintegrityfix/) the Zygisk companion reads
# from — this is what makes DEVICE integrity pass, and it must be run once after
# install (and again whenever the fingerprint expires). The secondary choice
# drops into RS maintenance.
# ============================================================================
echo "  ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
echo "  🧩  IntegrityNex"
echo "  ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
echo " "
echo "  🔊  Vol-Up   = Update Play Integrity fingerprint (autopif)"
echo "  🔉  Vol-Down = RS maintenance (keys / logs)"
echo " "

if confirm; then
    # --- PlayIntegrityFork: fetch/generate a fresh fingerprint ---
    [ -f "$MODDIR/skipmatchdevice" ] || MATCHFLAG=-m
    echo " "
    echo "  → Running autopif (needs an internet connection) ..."
    echo " "
    if sh "$MODDIR/autopif4.sh" $MATCHFLAG; then
        echo " "
        echo "  ✅ Fingerprint updated. Force-stop Google Play Services (or reboot),"
        echo "     then re-check Play Integrity."
    else
        echo " "
        echo "  ❌ autopif failed — check your internet connection and try again."
        exit 1
    fi
    # KernelSU/APatch auto-close the dialog on success; hold it open to show output.
    if [ "$KSU" = "true" -o "$APATCH" = "true" ] && [ "$KSU_NEXT" != "true" ] && [ "$KSU_SUKISU" != "true" ] && [ "$WKSU" != "true" ] && [ "$MMRL" != "true" ]; then
        echo " "
        echo "  Closing dialog in 20 seconds ..."
        sleep 20
    fi
    exit 0
fi

# ============================================================================
# RS maintenance branch (original TEESimulator-RS action)
# ============================================================================

# Debug builds ship diag.sh, adding a one-tap log export before the destructive clear-keys action.
if [ -f "$MODDIR/diag.sh" ]; then
    . "$MODDIR/diag.sh"
    echo " "
    echo "  📦 Export diagnostic logs to /sdcard/Download?"
    echo "  🔊  Vol-Up = export logs"
    echo "  🔉  Vol-Down = skip to clear keys"
    echo " "
    if confirm; then
        diag_export
        exit 0
    fi
fi

echo "  ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
echo "  ⚠️  $(_msg confirm_header)"
echo "  ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
echo " "
echo "  $(_msg confirm_warning_1)"
echo "  $(_msg confirm_warning_2)"
echo " "
echo "  🔊  $(_msg confirm_vol_up)"
echo "  🔉  $(_msg confirm_vol_down)"
echo " "

if ! confirm; then
    echo " "
    echo "  ❌ $(_msg confirm_cancelled)"
    exit 0
fi

if [ -d "$CONFIG_DIR/persistent_keys" ]; then
    rm -rf "$CONFIG_DIR/persistent_keys"
    mkdir -p "$CONFIG_DIR/persistent_keys"
    echo " "
    echo "  ✅ $(_msg confirm_cleared)"
else
    echo " "
    echo "  ℹ️  $(_msg confirm_not_found)"
fi
