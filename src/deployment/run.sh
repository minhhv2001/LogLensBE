#!/bin/sh
set -eu

BASE_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
SERVICE_NAME=LOGLENS
MAIN_CLASS=com.loglens.LogLensApplication
PID_PATH_NAME="$BASE_DIR/loglens.pid"
CONFIG_FILE="$BASE_DIR/resource/application.properties"
LOG_FILE="$BASE_DIR/logs/console.log"
PORT=${PORT:-1702}
HEAP_SIZE=${HEAP_SIZE:-512m}
STOP_TIMEOUT=${STOP_TIMEOUT:-100}
JAVA_BIN=${JAVA_BIN:-java}
if [ "$JAVA_BIN" = java ] && [ -n "${JAVA_HOME:-}" ]; then
    JAVA_BIN="$JAVA_HOME/bin/java"
fi

is_running() {
    [ -f "$PID_PATH_NAME" ] || return 1
    PID=$(cat "$PID_PATH_NAME")
    case "$PID" in ''|*[!0-9]*|0|1) return 1 ;; esac
    kill -0 "$PID" 2>/dev/null || return 1
    COMMAND=$(ps -p "$PID" -o args= 2>/dev/null) || return 1
    printf '%s\n' "$COMMAND" | grep -F -q -- "$MAIN_CLASS" || return 1
    printf '%s\n' "$COMMAND" | grep -F -q -- "$BASE_DIR/lib/"
}

check_port() {
    if command -v ss >/dev/null 2>&1; then
        ss -ltnH "sport = :$PORT" 2>/dev/null | grep -q .
    elif command -v lsof >/dev/null 2>&1; then
        lsof -nP -iTCP:"$PORT" -sTCP:LISTEN >/dev/null 2>&1
    else
        return 1
    fi
}

start_service() {
    if is_running; then
        echo "$SERVICE_NAME đang chạy, PID $PID."
        return 0
    fi
    if [ ! -f "$CONFIG_FILE" ] || [ ! -f "$BASE_DIR/lib/application.jar" ]; then
        echo "Thiếu lib/application.jar hoặc resource/application.properties trong $BASE_DIR."
        return 1
    fi
    if ! command -v "$JAVA_BIN" >/dev/null 2>&1; then
        echo "Không tìm thấy Java: $JAVA_BIN. Đặt JAVA_HOME hoặc JAVA_BIN đúng trên server."
        return 1
    fi
    if check_port; then
        echo "Cổng $PORT đang được sử dụng. Chọn cổng khác cho LogLens."
        return 1
    fi
    rm -f "$PID_PATH_NAME"
    mkdir -p "$BASE_DIR/logs"
    cd "$BASE_DIR" || return 1
    echo "Đang khởi động $SERVICE_NAME trên cổng $PORT..."
    nohup "$JAVA_BIN" "-Xmx$HEAP_SIZE" -classpath "$BASE_DIR/resource:$BASE_DIR/lib/*" \
        "$MAIN_CLASS" --spring.config.additional-location="file:$CONFIG_FILE" \
        --server.port="$PORT" >> "$LOG_FILE" 2>&1 < /dev/null &
    echo "$!" > "$PID_PATH_NAME"
    sleep 2
    if is_running; then
        echo "Tiến trình $SERVICE_NAME đã chạy, PID $PID. Xem log để xác nhận ứng dụng khởi động xong: $LOG_FILE"
    else
        rm -f "$PID_PATH_NAME"
        echo "$SERVICE_NAME đã thoát khi khởi động. Xem log: $LOG_FILE"
        return 1
    fi
}

stop_service() {
    if ! is_running; then
        rm -f "$PID_PATH_NAME"
        echo "$SERVICE_NAME không chạy; đã dọn PID cũ nếu có."
        return 0
    fi
    echo "Đang dừng $SERVICE_NAME, PID $PID..."
    kill "$PID"
    WAITED=0
    while is_running && [ "$WAITED" -lt "$STOP_TIMEOUT" ]; do
        sleep 1
        WAITED=$((WAITED + 1))
    done
    if is_running; then
        echo "$SERVICE_NAME chưa dừng sau $STOP_TIMEOUT giây. Giữ PID và không khởi động thêm tiến trình."
        return 1
    fi
    rm -f "$PID_PATH_NAME"
    echo "$SERVICE_NAME đã dừng."
}

case "${1:-}" in
    start)
        start_service
        ;;
    stop)
        stop_service
        ;;
    restart)
        stop_service && start_service
        ;;
    status)
        if is_running; then
            echo "$SERVICE_NAME đang chạy, PID $PID."
        else
            echo "$SERVICE_NAME không chạy."
            exit 1
        fi
        ;;
    *)
        echo "Usage: $0 {start|stop|restart|status}"
        exit 1
        ;;
esac
