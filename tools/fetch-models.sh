#!/usr/bin/env bash
# 下载本仓库不纳入版本管理的模型权重。
#
# 为什么不在仓库里：三个权重合计约 130 MB，直接提交会让每次 clone 都拉一遍。
# 它们是固定版本的开源权重，用脚本按需拉取更合适。
#
# 用法：
#   bash tools/fetch-models.sh
#
# 下载完成后重新构建即可，app/src/main/assets 下的路径与代码里写死的路径一致。

set -euo pipefail

cd "$(dirname "$0")/.."

LM_DIR="app/src/main/assets/lm"
CORRECT_DIR="app/src/main/assets/correct"
mkdir -p "$LM_DIR" "$CORRECT_DIR"

# chinese-ime-lm 的两个整句语言模型（Apache-2.0）
# 轻量版 4.25 MB：4 GB 及以下机型
# 标准版 25.5 MB：4 GB 以上机型
fetch() {
    local url="$1" dest="$2" name
    name="$(basename "$dest")"
    if [ -s "$dest" ]; then
        echo "已存在，跳过：$name"
        return 0
    fi
    echo "下载 $name ..."
    if command -v curl >/dev/null 2>&1; then
        curl -L --fail --retry 3 --progress-bar "$url" -o "$dest.part"
    elif command -v wget >/dev/null 2>&1; then
        wget -q --show-progress -O "$dest.part" "$url"
    else
        echo "需要 curl 或 wget" >&2
        return 1
    fi
    mv "$dest.part" "$dest"
    echo "完成：$name ($(du -h "$dest" | cut -f1))"
}

BASE_LM="https://github.com/metasequoiaime/chinese-ime-lm/releases/download/model-v1"
fetch "$BASE_LM/sentence-model.safetensors" "$LM_DIR/sentence-model.safetensors"
fetch "$BASE_LM/sentence-model-desktop.safetensors" "$LM_DIR/sentence-model-desktop.safetensors"

# MacBERT4CSC 中文纠错模型 INT8（Apache-2.0）
MACBERT_URL="https://hf-mirror.com/Xenova/macbert4csc-base-chinese/resolve/main/onnx/model_quantized.onnx"
fetch "$MACBERT_URL" "$CORRECT_DIR/macbert4csc_int8.onnx"

# MacBERT 词表（与上面的 onnx 配套，缺了模型无法分词）
VOCAB_URL="https://hf-mirror.com/Xenova/macbert4csc-base-chinese/resolve/main/vocab.txt"
fetch "$VOCAB_URL" "$CORRECT_DIR/macbert_vocab.txt"

echo
echo "全部就绪。现在可以构建：./gradlew assembleDebug"
