#!/system/bin/sh
MODDIR=${0%/*}

# Flush package resource cache once per module version so newly installed RROs map cleanly
STAMP="$MODDIR/.pkg_cache_cleared_121"
if [ ! -f "$STAMP" ]; then
    rm -rf /data/system/package_cache/*
    touch "$STAMP"
fi

# --- PC Mode Extended Display: let the pointer cross to the HDMI/DP display while PC Mode is on ---
# Stock libinputservice.so MouseCursorController::shouldCrossScreen() refuses to cross screens when
# persist.sys.zui.pcmode == 1. The payload is the stock library with only that one property name
# renamed to persist.sys.zui.xcross (same length, 4 bytes changed). `setprop persist.sys.zui.xcross 1`
# restores the stock "no crossing" behaviour without a reboot.
# post-fs-data runs before Magisk mounts module files, so the overlay is decided here every boot:
#  - only when the stock library is byte-identical to the one the payload was made from (OTA-safe);
#  - kill switch: touch $MODDIR/disable_xcross;
#  - boot guard: two boots in a row that never reach boot_completed remove the overlay.
STOCK_SHA=32337c86464695d2bc2278c3f648fbf8e52b88f08d25ac7ec4add15a12e4abdf
PAYLOAD="$MODDIR/payload/libinputservice.so"
OVL="$MODDIR/system/lib64/libinputservice.so"
PENDING="$MODDIR/.xcross_pending"
LOG="$MODDIR/xcross.log"

remove_xcross() {
    rm -f "$OVL"
    rmdir "$MODDIR/system/lib64" 2>/dev/null
    rm -f "$PENDING"
    echo "$(date '+%F %T') overlay off: $1" >> "$LOG"
}

if [ -f "$PENDING" ]; then
    N=$(cat "$PENDING" 2>/dev/null)
    case "$N" in ''|*[!0-9]*) N=0 ;; esac
    N=$((N + 1))
    if [ "$N" -ge 2 ]; then
        touch "$MODDIR/disable_xcross"
        remove_xcross "boot guard ($N boots without boot_completed)"
    else
        echo "$N" > "$PENDING"
    fi
fi

if [ -f "$MODDIR/disable_xcross" ]; then
    [ -f "$OVL" ] && remove_xcross "disable_xcross present"
elif [ ! -f "$PAYLOAD" ]; then
    [ -f "$OVL" ] && remove_xcross "payload missing"
elif [ "$(sha256sum /system/lib64/libinputservice.so 2>/dev/null | cut -d' ' -f1)" != "$STOCK_SHA" ]; then
    remove_xcross "stock libinputservice.so changed (OTA?)"
else
    mkdir -p "$MODDIR/system/lib64"
    if ! cmp -s "$PAYLOAD" "$OVL" 2>/dev/null; then
        cat "$PAYLOAD" > "$OVL"
    fi
    chmod 0644 "$OVL"
    chown 0:0 "$OVL"
    chcon u:object_r:system_lib_file:s0 "$OVL"
    [ -f "$PENDING" ] || echo 0 > "$PENDING"
fi
