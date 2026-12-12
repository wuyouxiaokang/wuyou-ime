#!/usr/bin/env bash
# 从 GitHub Release 下载模型权重到 assets 目录。
#
# 为什么模型不直接放在仓库里：三个权重合计约 128 MB，
# 其中一个接近 99 MB，Git clone 会变成很慢的一次大文件拉取，
# 而这份权重与代码无关，放 Release 附件更合适。
#
# 用法：
#   bash tools/fetch-models.sh          # 缺什么补什么
#   bash tools/fetch-models.sh --force  # 全部重新下载
#
# APK 构建完成后模型已经打进包里，终端用户不需要运行这个脚本。

set -euo pipefail

cd "$(dirname "$0")/.."

LM_DIR="app/src/main/assets/lm"
CORRECT_DIR="app/src/main/assets/correct"
mkdir -p "$LM_DIR" "$CORRECT_DIR"

FORCE=0
if [ "${1:-}" = "--force" ]; then FORCE=1; fi

# 模型与代码版本一起发布在 models-v1 这个 release 下
BASE="https://github.com/wuyouxiaokang/wuyou-ime/releases/download/models-v1"

fetch() {
    local name="$1" dir="$2"
    local dest="$dir/$name"
    if [ "$FORCE" -eq 0 ] && [ -s "$dest" ]; then
        echo "已存在，跳过：$name"
        return 0
    fi
    echo "下载 $name ..."
    if command -v curl >/dev/null 2>&1; then
        curl -L --fail --retry 3 --progress-bar "$BASE/$name" -o "$dest.part"
    elif command -v wget >/dev/null 2>&1; then
        wget --show-progress -O "$dest.part" "$BASE/$name"
    else
        echo "需要 curl 或 wget 其中之一" >&2
        return 1
    fi
    mv "$dest.part" "$dest"
    echo "  完成：$name"
}

fetch "sentence-model.safetensors"         "$LM_DIR"
fetch "sentence-model-desktop.safetensors" "$LM_DIR"
fetch "macbert4csc_int8.onnx"              "$CORRECT_DIR"
fetch "macbert_vocab.txt"                  "$CORRECT_DIR"

echo
echo "模型已就位。现在可以构建：./gradlew assembleDebug"
