#!/bin/sh
# MC server control: start|stop|restart|status|cmd <text>|log [n]
DIR=$(cat /root/mc_dir 2>/dev/null)
DIR=${DIR:-/root/Desktop/mc_26_4_forge_server}
FIFO=/root/.mc_in
LOG=$DIR/server_console.log

running() {
    ps w 2>/dev/null | grep '[s]erver.jar' >/dev/null 2>&1 && return 0
    ps w 2>/dev/null | grep '[f]orge' >/dev/null 2>&1 && return 0
    return 1
}

case "$1" in
start)
    mkdir -p "$DIR"
    [ -p "$FIFO" ] || mkfifo -m 600 "$FIFO"
    if running; then echo "already running"; exit 0; fi
    cd "$DIR" || exit 1
    nohup sh -c "tail -f $FIFO | sh run.sh nogui >> $LOG 2>&1" >/dev/null 2>&1 &
    echo "started"
    ;;
stop)
    pkill -f 'server\.jar' 2>/dev/null
    pkill -f 'forge' 2>/dev/null
    echo "stop sent"
    ;;
restart)
    "$0" stop
    sleep 2
    "$0" start
    ;;
status)
    if running; then echo "running"; else echo "stopped"; fi
    ;;
cmd)
    shift
    running || { echo "server not running"; exit 1; }
    [ -p "$FIFO" ] || { echo "no console fifo"; exit 1; }
    printf '%s\n' "$*" > "$FIFO" && echo "sent"
    ;;
log)
    tail -n "${2:-120}" "$LOG" 2>/dev/null || echo "(no log)"
    ;;
*)
    echo "usage: mcctl.sh start|stop|restart|status|cmd <text>|log [n]"
    ;;
esac
