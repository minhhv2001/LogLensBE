#!/bin/sh
set -eu

BASE_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
cd "$BASE_DIR"

JAVA_BIN=java
if [ -n "${JAVA_HOME:-}" ]; then
    JAVA_BIN="$JAVA_HOME/bin/java"
fi

exec "$JAVA_BIN" -classpath "$BASE_DIR/resource:$BASE_DIR/lib/*" \
    com.loglens.LogLensApplication \
    --spring.config.additional-location="file:$BASE_DIR/resource/application.properties" "$@"
