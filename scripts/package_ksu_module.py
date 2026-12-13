import os
import zipfile

ROOT_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DIST_DIR = os.path.join(ROOT_DIR, "dist")
APK_PATH = os.path.join(DIST_DIR, "AIOrb-LSPosed.apk")
ZIP_PATH = os.path.join(DIST_DIR, "AIOrb-OriginOS5-KSU-Module.zip")

UPDATE_BINARY = """#!/sbin/sh
umask 022
ui_print() { echo "$1"; }
OUTFD=$2
ZIPFILE=$3
mount /data 2>/dev/null
[ -f /data/adb/magisk/util_functions.sh ] && . /data/adb/magisk/util_functions.sh
[ -f /data/adb/ksu/bin/busybox ] && alias unzip='/data/adb/ksu/bin/busybox unzip'
if type install_module >/dev/null 2>&1; then
  install_module
  exit 0
fi
MODID=aiorb_originos5
MODPATH=/data/adb/modules_update/$MODID
rm -rf "$MODPATH"
mkdir -p "$MODPATH"
unzip -o "$ZIPFILE" -x 'META-INF/*' -d "$MODPATH" >&2
. "$MODPATH/customize.sh"
exit 0
"""

UPDATER_SCRIPT = "#MAGISK\n"

MODULE_PROP = """id=aiorb_originos5
name=Apple AI 灵动岛融合光球 & 多智能体切换 (OriginOS 5)
version=v1.2.0
versionCode=120
author=zsdrssbndd
description=OriginOS 5 灵动岛无缝融合版 Apple AI 液态光球（待机呼吸+全彩丝绸语音律动+深浅色玻璃），支持长按电源键一键切换 DeepSeek API 智能体 / Google Gemini / 蓝心小V
"""

CUSTOMIZE_SH = """SKIPUNZIP=0
ui_print "=========================================="
ui_print "  Apple AI 液态光球唤醒动画 · OriginOS 5  "
ui_print "=========================================="
ui_print "- 正在安装 LSPosed 动画模块 APK..."

APK_FILE="$MODPATH/AIOrb-LSPosed.apk"
if [ -f "$APK_FILE" ]; then
  cp -f "$APK_FILE" /data/local/tmp/AIOrb-LSPosed.apk
  chmod 644 /data/local/tmp/AIOrb-LSPosed.apk
  if pm install -r /data/local/tmp/AIOrb-LSPosed.apk >/dev/null 2>&1; then
    ui_print "- APK 安装成功 (com.shibo.aiorb)"
    pm grant com.shibo.aiorb android.permission.RECORD_AUDIO >/dev/null 2>&1
    appops set com.shibo.aiorb SYSTEM_ALERT_WINDOW allow >/dev/null 2>&1
    appops set com.shibo.aiorb WRITE_SETTINGS allow >/dev/null 2>&1
  else
    ui_print "! 自动安装 APK 失败，请解压模块手动安装 AIOrb-LSPosed.apk"
  fi
  rm -f /data/local/tmp/AIOrb-LSPosed.apk
fi

ui_print "------------------------------------------"
ui_print "  下一步操作（仅首次需要）："
ui_print "  1. 打开 LSPosed 管理器 -> 模块"
ui_print "  2. 启用「Apple AI 光球模块」并勾选「蓝心小V」"
ui_print "  3. 强制停止一次蓝心小V即可生效！"
ui_print "=========================================="
"""

SERVICE_SH = """#!/system/bin/sh
MODDIR=${0%/*}
(
  until [ "$(getprop sys.boot_completed)" = "1" ]; do
    sleep 3
  done
  if ! pm path com.shibo.aiorb >/dev/null 2>&1; then
    if [ -f "$MODDIR/AIOrb-LSPosed.apk" ]; then
      cp -f "$MODDIR/AIOrb-LSPosed.apk" /data/local/tmp/AIOrb-LSPosed.apk
      chmod 644 /data/local/tmp/AIOrb-LSPosed.apk
      pm install -r /data/local/tmp/AIOrb-LSPosed.apk >/dev/null 2>&1
      rm -f /data/local/tmp/AIOrb-LSPosed.apk
    fi
  fi
) &
"""

def add_utf8_lf(zf, arcname, text, mode=0o644):
    clean = text.replace("\r\n", "\n")
    zi = zipfile.ZipInfo(arcname)
    zi.compress_type = zipfile.ZIP_DEFLATED
    zi.create_system = 3
    zi.external_attr = (mode & 0xFFFF) << 16
    zf.writestr(zi, clean.encode("utf-8"))

if __name__ == "__main__":
    assert os.path.exists(APK_PATH), f"APK not found: {APK_PATH}"
    with zipfile.ZipFile(ZIP_PATH, "w", compression=zipfile.ZIP_DEFLATED) as zf:
        add_utf8_lf(zf, "META-INF/com/google/android/update-binary", UPDATE_BINARY, 0o755)
        add_utf8_lf(zf, "META-INF/com/google/android/updater-script", UPDATER_SCRIPT, 0o644)
        add_utf8_lf(zf, "module.prop", MODULE_PROP, 0o644)
        add_utf8_lf(zf, "customize.sh", CUSTOMIZE_SH, 0o755)
        add_utf8_lf(zf, "service.sh", SERVICE_SH, 0o755)

        zi = zipfile.ZipInfo("AIOrb-LSPosed.apk")
        zi.compress_type = zipfile.ZIP_DEFLATED
        zi.create_system = 3
        zi.external_attr = (0o644 & 0xFFFF) << 16
        with open(APK_PATH, "rb") as f:
            zf.writestr(zi, f.read())
    print("Packaged:", ZIP_PATH)
