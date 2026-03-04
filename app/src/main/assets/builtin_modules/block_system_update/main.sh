#!/system/bin/sh

file1="/storage/emulated/0/Download/downloaded_rom"
file2="/storage/emulated/0/downloaded_rom"
dir1="/storage/emulated/0/Download"
content="downloaded_rom_block_update"

get_status() {
    if [ -f "$file1" ] || [ -f "$file2" ]; then
        echo "1"
    else
        echo "0"
    fi
}

if [ "$ACTION" = "status" ]; then
    get_status
    exit 0
fi


if [ "$(get_status)" = "1" ]; then
    rm -f "$file1"
    rm -f "$file2"
    echo "已关闭阻止系统包下载"
else
    mkdir -p "$dir1"
    echo "$content" > "$file1"
    echo "$content" > "$file2"
    echo "已开启阻止系统包下载"
fi
