#!/system/bin/sh
am start -n com.android.phone/com.android.phone.ShowOrHideOnly2G || am start -a android.intent.action.DIAL -d "tel:*%23*%232288%23*%23*"
