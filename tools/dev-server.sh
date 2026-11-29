#!/usr/bin/env bash
# Dev server control: start, stop, restart and report the Fabric runServer process without
# waiting on Gradle by hand. The server runs in the background with its output in
# run/logs/dev-server.log; readiness is the RCON line.
#
#   tools/dev-server.sh start|stop|restart|status|log
#
# JAVA_HOME must point at a JDK 21 install; the wrapper refuses anything else.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
LOG="$ROOT/run/logs/dev-server.log"
PIDFILE="$ROOT/run/dev-server.pid"
LOCK="$ROOT/run/harpy/session.lock"
export JAVA_HOME="${JAVA_HOME:-$HOME/.local/jdk21}"
READY_TIMEOUT="${READY_TIMEOUT:-180}"

mkdir -p "$ROOT/run/logs"

server_pid() {
    if [[ -f "$PIDFILE" ]]; then
        local pid
        pid="$(cat "$PIDFILE")"
        if kill -0 "$pid" 2>/dev/null; then
            printf '%s' "$pid"
            return 0
        fi
    fi
    # Fall back to the JVM that holds the world lock.
    pgrep -f 'fabric.dli.env=server' | head -n 1 || true
}

stop_server() {
    local pid
    pid="$(server_pid)"
    # The launcher and the JVM it starts are separate processes; killing only the launcher
    # leaves the world open and the next start reports "already running".
    local pids="$pid $(pgrep -f 'fabric.dli.env=server' | tr '\n' ' ')"
    if [[ -z "${pids// /}" ]]; then
        echo "not running"
        rm -f "$PIDFILE"
        return 0
    fi
    for pid in $pids; do
        kill "$pid" 2>/dev/null || true
    done
    for _ in $(seq 1 40); do
        local alive=""
        for pid in $pids; do
            kill -0 "$pid" 2>/dev/null && alive="$alive $pid"
        done
        [[ -z "$alive" ]] && break
        sleep 0.5
    done
    for pid in $pids; do
        kill -0 "$pid" 2>/dev/null && kill -9 "$pid" 2>/dev/null || true
    done
    for _ in $(seq 1 40); do
        [[ -e "$LOCK" ]] || break
        sleep 0.25
    done
    rm -f "$PIDFILE"
    echo "stopped"
}

start_server() {
    local pid
    pid="$(server_pid)"
    if [[ -n "$pid" ]]; then
        echo "already running (pid $pid)"
        return 0
    fi
    cd "$ROOT"
    : > "$LOG"
    # Detached on purpose: the caller gets its prompt back at once, and readiness is checked
    # separately with `wait`. Gradle keeps the JVM in its own process group, so the console
    # closing does not take the server with it.
    setsid ./gradlew runServer --console=plain >>"$LOG" 2>&1 < /dev/null &
    pid=$!
    echo "$pid" > "$PIDFILE"
    disown "$pid" 2>/dev/null || true
    echo "starting (pid $pid), log: $LOG"
}

wait_server() {
    local pid
    pid="$(server_pid)"
    if [[ -z "$pid" ]]; then
        echo "not running" >&2
        return 1
    fi
    for _ in $(seq 1 $((READY_TIMEOUT * 2))); do
        if grep -q 'RCON running' "$LOG" 2>/dev/null; then
            echo "ready (pid $pid)"
            return 0
        fi
        if ! kill -0 "$pid" 2>/dev/null; then
            echo "exited before ready; tail of $LOG:" >&2
            tail -n 20 "$LOG" >&2
            rm -f "$PIDFILE"
            return 1
        fi
        sleep 0.5
    done
    echo "no RCON line after ${READY_TIMEOUT}s; see $LOG" >&2
    return 1
}

case "${1:-status}" in
    start) start_server ;;
    stop) stop_server ;;
    restart) stop_server && start_server ;;
    wait) wait_server ;;
    status)
        pid="$(server_pid)"
        if [[ -n "$pid" ]]; then
            if grep -q 'RCON running' "$LOG" 2>/dev/null; then
                echo "ready (pid $pid)"
            else
                echo "starting (pid $pid), last log line: $(tail -n 1 "$LOG" 2>/dev/null)"
            fi
        else
            echo "not running"
        fi
        ;;
    log) tail -n "${2:-40}" "$LOG" ;;
    *) echo "usage: $0 {start|stop|restart|status|log [lines]}" >&2; exit 2 ;;
esac
