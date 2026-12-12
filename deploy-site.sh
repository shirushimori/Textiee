#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
cp -f "$HOME/Downloads/Textiee/Textiee-chat-debug.apk" "$ROOT/site/Textiee-chat-debug.apk"
cd "$ROOT/site"
npx vercel deploy --yes --prod
