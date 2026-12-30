#!/usr/bin/env bash
# 从仓库 Secrets 探测签名格式：qianming=密钥（base64 的 p12/jks 或原始文本），mima=密码。
# 不打印任何 secret 值；只把路径/密码/别名写进 GITHUB_ENV 供 Gradle 读。
set -u
if [ -z "${QIANMING:-}" ] || [ -z "${MIMA:-}" ]; then
  echo "::error::签名 Secret 缺失（qianming/mima），拒绝构建未签名包"
  exit 1
fi
mkdir -p "$RUNNER_TEMP/signing"
KS="$RUNNER_TEMP/signing/keystore.bin"

try_keystore() {
  # $1=文件；成功时把别名写到 stdout
  local out
  out=$(keytool -list -keystore "$1" -storepass "$MIMA" 2>/dev/null) || return 1
  local alias
  alias=$(printf '%s\n' "$out" | grep -i 'PrivateKeyEntry' | head -1 | cut -d',' -f1 | sed 's/^ *//;s/ *$//')
  if [ -z "$alias" ]; then
    alias=$(printf '%s\n' "$out" | grep -E ',.*Entry' | head -1 | cut -d',' -f1 | sed 's/^ *//;s/ *$//')
  fi
  [ -n "$alias" ] || return 1
  printf '%s' "$alias"
}

ALIAS=""
# 1) base64 解码（容忍换行/空格）
if printf '%s' "$QIANMING" | tr -d ' \t\r\n' | base64 -d > "$KS" 2>/dev/null && [ -s "$KS" ]; then
  ALIAS=$(try_keystore "$KS") || ALIAS=""
fi
# 2) 原始文本直接写文件（多行格式如 asplayer 的 base64+密码+别名时取第一行再试）
if [ -z "$ALIAS" ]; then
  printf '%s' "$QIANMING" > "$KS"
  ALIAS=$(try_keystore "$KS") || ALIAS=""
fi
if [ -z "$ALIAS" ]; then
  FIRST_LINE=$(printf '%s' "$QIANMING" | head -1 | tr -d ' \t\r')
  if printf '%s' "$FIRST_LINE" | base64 -d > "$KS" 2>/dev/null && [ -s "$KS" ]; then
    ALIAS=$(try_keystore "$KS") || ALIAS=""
  fi
fi
if [ -z "$ALIAS" ]; then
  echo "::error::无法用 mima 打开 qianming（base64 与原始文本都试过）。请确认 qianming 是 p12/jks 的 base64、mima 是 store 密码。"
  exit 1
fi
echo "签名密钥探测成功（别名已提取，值不打印）"
{
  echo "KEYSTORE_PATH=$KS"
  echo "KEYSTORE_PASSWORD=$MIMA"
  echo "KEY_ALIAS=$ALIAS"
  echo "KEY_PASSWORD=$MIMA"
} >> "$GITHUB_ENV"
