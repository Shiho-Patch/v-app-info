#!/system/bin/sh
am start -n com.vivo.audiofx/com.vivo.audiofx.controlpanel.MainActivity \
  --ei android.media.extra.AUDIO_SESSION 0 \
  --es android.media.extra.PACKAGE_NAME "dev.xw.androidtoolkit" \
  --ei android.media.extra.CONTENT_TYPE 0
