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
    local force="${1:-}"
    local pid
    pid="$(server_pid)"
    local pids="$pid $(pgrep -f 'fabric.dli.env=server' | tr '\n' ' ')"
    if [[ -z "${pids// /}" ]]; then
        echo "not running"
        rm -f "$PIDFILE"
        return 0
    fi
    for pid in $pids; do
        if [[ "$force" == "--force" ]]; then
            kill -9 "$pid" 2>/dev/null || true
        else
            kill "$pid" 2>/dev/null || true
        fi
    done
    if [[ "$force" != "--force" ]]; then
        # Five seconds is plenty for a save-less dev server; waiting longer just annoys.
        for _ in $(seq 1 10); do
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
    fi
    for _ in $(seq 1 20); do
        [[ -e "$LOCK" ]] || break
        sleep 0.1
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
    rm -rf "$ROOT/run/.fabric/processedMods"
    local args="$ROOT/build/loom-cache/argFiles/runServer"
    # The fast path only runs compiled classes; if a source file is newer than the newest
    # compiled class it would serve stale code, so Gradle takes over in that case. Comparing
    # the newest files matters: a directory's mtime does not move when a file inside changes.
    local fresh="no"
    local newest_class newest_src
    newest_class="$(find "$ROOT/build/classes/java/main" -name '*.class' -printf '%T@\n' 2>/dev/null \
        | sort -n | tail -n 1)"
    newest_src="$(find "$ROOT/src/main" -type f -printf '%T@\n' 2>/dev/null | sort -n | tail -n 1)"
    if [[ -n "$newest_class" && -n "$newest_src" ]] \
        && awk -v c="$newest_class" -v s="$newest_src" 'BEGIN { exit !(c >= s) }'; then
        fresh="yes"
    fi
    if [[ -f "$args" && "$fresh" == "yes" && "${1:-}" != "--gradle" ]]; then
        # Direct launch: Gradle only built the classpath, the JVM starts in a second or two.
        # Gradle starts the game with run/ as the working directory; the direct launch has to
        # do the same or the server looks for eula.txt and the world in the project root.
        ( cd "$ROOT/run" && exec setsid "$JAVA_HOME/bin/java" \
            -Dfabric.dli.config="$ROOT/.gradle/loom-cache/launch.cfg" \
            -Dfabric.dli.env=server \
            -Dfabric.dli.main=net.fabricmc.loader.impl.launch.knot.KnotServer \
            -Dfile.encoding=UTF-8 \
            @"$args" net.fabricmc.devlaunchinjector.Main nogui ) >>"$LOG" 2>&1 < /dev/null &
    else
        setsid ./gradlew runServer --console=plain >>"$LOG" 2>&1 < /dev/null &
    fi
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
    start) start_server "${2:-}" ;;
    stop) stop_server ;;
    restart) stop_server "${2:-}" && start_server "${2:-}" ;;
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
