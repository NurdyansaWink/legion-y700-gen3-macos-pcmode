#!/system/bin/sh
# Generates a selective non-game PC Mode window policy from ZUI's own preload XML
# so social, messaging, streaming, browser, and productivity apps (WhatsApp, Facebook,
# Instagram, Netflix, Meet, etc.) unlock Maximize/Restore + Resize while games and
# critical system/IME packages retain Lenovo's stock protections.

PRELOAD="/data/system/zui/pcmode/preload-pcmode_app_window_config.xml"
CLOUD="/data/system/zui/pcmode/pcmode_app_window_config.xml"
STAGING="/data/system/zui/pcmode/.macos_unlock_staging.xml"
MARKER="zui_macos_pcmode_selective_unlock"
POLICY_VER="901"

[ -f "$PRELOAD" ] || exit 0

# Skip regeneration if our current policy version is already active in cloud config
if [ -f "$CLOUD" ] && grep -q "$MARKER" "$CLOUD" 2>/dev/null && grep -q "versionCode=\"$POLICY_VER\"" "$CLOUD" 2>/dev/null; then
    exit 0
fi

awk -v marker="$MARKER" -v ver="$POLICY_VER" '
BEGIN {
    # Non-game apps locked fullscreen+toggleIcon+resize by ZUI: unlock maximize, resize, and freeform startup
    split("com.whatsapp com.google.android.apps.tachyon com.microsoft.office.lync15 " \
          "com.netflix.mediaclient com.google.android.apps.youtube.kids com.amazon.ziggy.android " \
          "tv.danmaku.bilibilihd com.tencent.qqlive com.netease.cloudmusic com.tencent.qqmusicpad " \
          "com.UCMobile com.mx.browser ru.yandex.searchplugin ru.yandex.disk " \
          "com.jideos.jnotes com.adsk.sketchbook com.wacom.bamboopapertab com.photosir.flashpaint " \
          "com.xt.retouch com.versa.vanilla com.versa.magicut com.taobao.taobao com.taobao.trip " \
          "com.uber.restaurants com.google.android.apps.adm com.autonavi.minimap com.tencent.map " \
          "com.moji.pad io.moreless.tide com.jjwxc.reader com.chaoxing.mobile com.netease.vopen " \
          "cn.com.langeasy.LangEasyLexis com.youdao.kiddict jp.softbank.mb.plusmessage " \
          "net.nurik.roman.muzei", a, " ")
    for (i in a) full_unlock[a[i]] = 1

    # Non-game portrait apps locked toggleIcon/resize by ZUI: keep portrait startup, unlock maximize + resize
    split("com.facebook.katana com.facebook.lite com.instagram.android com.snapchat.android " \
          "in.startv.hotstar com.lazada.android com.tmall.wireless com.xunmeng.pinduoduo " \
          "com.taobao.idlefish com.sankuai.meituan com.koudai.weidian.buyer com.fenqile.fenqile " \
          "com.xingin.xhs com.smile.gifmaker com.kwai.video com.immomo.momo cn.soulapp.android " \
          "com.samsundot.talking com.tencent.tim com.truecaller com.kugou.android cn.kuwo.player " \
          "com.luna.music com.ximalaya.ting.android com.xs.fm com.baidu.video " \
          "com.cctv.yangshipin.app.androidp com.le123.ysdq ybtv.icntv.ott " \
          "com.netease.newsreader.activity com.ss.android.article.lite jp.co.yahoo.android.yjtop " \
          "com.mt.mtxx.mtxx com.lloo.w.painting com.handwriting.makefont com.baidu.baidutranslate " \
          "com.gotokeep.keep com.taptap com.yxhjandroid1.uhouzzdis " \
          "com.maps.voice.navigation.traffic.gps.location.route.driving.directions", b, " ")
    for (i in b) toggle_unlock[b[i]] = 1

    mode = 0
}
/^<\?xml/ {
    print $0
    print "<!-- " marker " v" ver " -->"
    next
}
{
    line = $0
    if (line ~ /versionName="[0-9.]+"/) {
        sub(/versionName="[0-9.]+"/, "versionName=\"1.99.1\"", line)
    }
    if (line ~ /versionCode="[0-9]+"/) {
        sub(/versionCode="[0-9]+"/, "versionCode=\"" ver "\"", line)
    }

    if (line ~ /<App[[:space:]]/ && line ~ /packageName="[^"]+"/) {
        pkg = line
        sub(/.*packageName="/, "", pkg)
        sub(/".*/, "", pkg)
        if (pkg in full_unlock) {
            mode = 2
        } else if (pkg in toggle_unlock) {
            mode = 1
        } else {
            mode = 0
        }
        print line
        next
    }

    if (mode > 0) {
        if (line ~ /<\/App>/) {
            mode = 0
            print line
            next
        }
        if (line ~ /<Unsupported>toggleIcon<\/Unsupported>/ || line ~ /<Unsupported>resize<\/Unsupported>/) {
            next
        }
        if (mode == 2 && line ~ /<StartUp>fullscreen<\/StartUp>/) {
            next
        }
    }

    print line
}
' "$PRELOAD" > "$STAGING"

if [ ! -s "$STAGING" ]; then
    rm -f "$STAGING"
    exit 1
fi

chown system:system "$STAGING" 2>/dev/null || true
chmod 600 "$STAGING" 2>/dev/null || true
chcon u:object_r:system_data_file:s0 "$STAGING" 2>/dev/null || true

# Trigger ZUI PcModeAppWindowConfig$UpdateReceiver for live RAM reload + persistent copy
am broadcast -a com.zui.server.pcmode.action.CONFIG_UPDATE \
    --es com.zui.server.pcmode.extra.CONFIG_FILE_PATH "$STAGING" >/dev/null 2>&1

sleep 1
rm -f "$STAGING" 2>/dev/null || true
