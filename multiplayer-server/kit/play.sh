#!/bin/sh
set -eu
cd "$(dirname "$0")"
bind=127.0.0.1
if [ "${1:-}" = lan ]; then
    bind=0.0.0.0
    echo "LAN mode. Use the computer's LAN address instead of 127.0.0.1."
fi
exec java -Dushu.bind="$bind" -cp "multiplayer-server.jar:lib/*" ru.eljah.ushu.LocalGame
