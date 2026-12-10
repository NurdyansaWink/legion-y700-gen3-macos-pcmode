#!/system/bin/sh
MODDIR=${0%/*}

# Flush package resource cache once per module version so newly installed RROs map cleanly
STAMP="$MODDIR/.pkg_cache_cleared_121"
if [ ! -f "$STAMP" ]; then
    rm -rf /data/system/package_cache/*
    touch "$STAMP"
fi
