#!/usr/bin/env bash
# Atomic per-emulator lock helper for coordinating multiple agents on one host.
#
# Usage:
#   scripts/emulator-lock.sh acquire <serial> [--owner <id>] [--wait <seconds>]
#   scripts/emulator-lock.sh release <serial> [--owner <id>] [--force]
#   scripts/emulator-lock.sh status [<serial>]
#
# Environment overrides:
#   EMULATOR_LOCK_DIR          Lock directory root (default: /tmp/android-emulator-locks)
#   EMULATOR_LOCK_TTL_SECONDS  Lock expiry in seconds (default: 900)
#   EMULATOR_LOCK_OWNER        Default owner ID (default: current git worktree root or PWD)

set -euo pipefail

LOCK_ROOT="${EMULATOR_LOCK_DIR:-/tmp/android-emulator-locks}"
TTL_SECONDS="${EMULATOR_LOCK_TTL_SECONDS:-900}"

default_owner() {
    if [[ -n "${EMULATOR_LOCK_OWNER:-}" ]]; then
        printf '%s' "$EMULATOR_LOCK_OWNER"
    elif git rev-parse --show-toplevel >/dev/null 2>&1; then
        git rev-parse --show-toplevel
    else
        pwd
    fi
}

sanitize_serial() {
    printf '%s' "$1" | tr -c 'A-Za-z0-9._-' '_'
}

now_epoch() {
    date +%s
}

lock_path() {
    printf '%s/%s.lock' "$LOCK_ROOT" "$(sanitize_serial "$1")"
}

read_field() {
    local meta="$1" key="$2"
    [[ -f "$meta" ]] || return 0
    awk -F= -v k="$key" '$1 == k { print substr($0, index($0, "=") + 1); exit }' "$meta"
}

write_metadata() {
    local dir="$1" serial="$2" owner="$3" now="$4"
    local expires=$((now + TTL_SECONDS))
    local tmp="$dir/meta.tmp.$$"
    cat >"$tmp" <<EOF
serial=$serial
owner=$owner
acquired_at=$now
expires_at=$expires
pid=$$
EOF
    mv "$tmp" "$dir/meta"
}

is_expired() {
    local dir="$1" now="$2"
    local meta="$dir/meta"
    if [[ ! -f "$meta" ]]; then
        # Brief grace period in case another process just created the lock dir.
        sleep 0.1
        [[ -f "$meta" ]] || return 0
    fi
    local expires
    expires="$(read_field "$meta" expires_at)"
    [[ -z "$expires" || "$now" -gt "$expires" ]]
}

reclaim_stale() {
    local dir="$1"
    local stale="${dir}.stale.$$"
    if mv "$dir" "$stale" 2>/dev/null; then
        rm -rf "$stale"
        return 0
    fi
    return 1
}

cmd_acquire() {
    local serial="${1:-}"
    [[ -n "$serial" ]] || { echo "Usage: $0 acquire <serial> [--owner <id>] [--wait <seconds>]" >&2; exit 2; }
    shift

    local owner wait_seconds=0
    owner="$(default_owner)"
    while [[ $# -gt 0 ]]; do
        case "$1" in
            --owner) owner="${2:?--owner requires a value}"; shift 2 ;;
            --wait)  wait_seconds="${2:?--wait requires a value}"; shift 2 ;;
            *) echo "Unknown option: $1" >&2; exit 2 ;;
        esac
    done

    mkdir -p "$LOCK_ROOT"
    local dir deadline
    dir="$(lock_path "$serial")"
    deadline=$(( $(now_epoch) + wait_seconds ))

    while true; do
        local now
        now="$(now_epoch)"

        if mkdir "$dir" 2>/dev/null; then
            write_metadata "$dir" "$serial" "$owner" "$now"
            echo "LOCKED $serial by $owner (ttl=${TTL_SECONDS}s)"
            return 0
        fi

        local current_owner expires
        current_owner="$(read_field "$dir/meta" owner)"
        expires="$(read_field "$dir/meta" expires_at)"

        if [[ -n "$current_owner" && "$current_owner" == "$owner" ]]; then
            write_metadata "$dir" "$serial" "$owner" "$now"
            echo "RENEWED $serial by $owner (ttl=${TTL_SECONDS}s)"
            return 0
        fi

        if is_expired "$dir" "$now"; then
            reclaim_stale "$dir" || true
            continue
        fi

        local remaining=$(( ${expires:-$now} - now ))
        if [[ "$now" -ge "$deadline" ]]; then
            echo "BUSY $serial: held by ${current_owner:-unknown} (${remaining}s remaining)" >&2
            return 1
        fi

        local sleep_for=5
        local time_left=$((deadline - now))
        (( time_left < sleep_for )) && sleep_for=$time_left
        sleep "$sleep_for"
    done
}

cmd_release() {
    local serial="${1:-}"
    [[ -n "$serial" ]] || { echo "Usage: $0 release <serial> [--owner <id>] [--force]" >&2; exit 2; }
    shift

    local owner force=0
    owner="$(default_owner)"
    while [[ $# -gt 0 ]]; do
        case "$1" in
            --owner) owner="${2:?--owner requires a value}"; shift 2 ;;
            --force) force=1; shift ;;
            *) echo "Unknown option: $1" >&2; exit 2 ;;
        esac
    done

    local dir
    dir="$(lock_path "$serial")"
    if [[ ! -d "$dir" ]]; then
        echo "FREE $serial (no lock held)"
        return 0
    fi

    local current_owner
    current_owner="$(read_field "$dir/meta" owner)"
    if [[ "$force" -eq 1 || -z "$current_owner" || "$current_owner" == "$owner" ]]; then
        rm -rf "$dir"
        echo "RELEASED $serial"
        return 0
    fi

    echo "REFUSED $serial: lock is held by $current_owner (not $owner). Use --force to override." >&2
    return 1
}

print_one_status() {
    local dir="$1" serial="$2" now="$3"
    if [[ ! -d "$dir" ]]; then
        echo "FREE $serial"
        return 0
    fi
    local current_owner expires
    current_owner="$(read_field "$dir/meta" owner)"
    expires="$(read_field "$dir/meta" expires_at)"
    if [[ -z "$expires" || "$now" -gt "$expires" ]]; then
        echo "STALE $serial (was held by ${current_owner:-unknown})"
        return 0
    fi
    local remaining=$((expires - now))
    echo "LOCKED $serial by ${current_owner:-unknown} (${remaining}s remaining)"
    return 1
}

cmd_status() {
    local serial="${1:-}"
    local now
    now="$(now_epoch)"

    if [[ -n "$serial" ]]; then
        print_one_status "$(lock_path "$serial")" "$serial" "$now"
        return $?
    fi

    if [[ ! -d "$LOCK_ROOT" ]]; then
        echo "No active emulator locks."
        return 0
    fi

    local found=0
    for dir in "$LOCK_ROOT"/*.lock; do
        [[ -d "$dir" ]] || continue
        found=1
        local s
        s="$(read_field "$dir/meta" serial)"
        [[ -n "$s" ]] || s="$(basename "$dir" .lock)"
        print_one_status "$dir" "$s" "$now" || true
    done

    [[ "$found" -eq 1 ]] || echo "No active emulator locks."
    return 0
}

case "${1:-}" in
    acquire) shift; cmd_acquire "$@" ;;
    release) shift; cmd_release "$@" ;;
    status)  shift; cmd_status "$@" ;;
    *)
        echo "Usage: $0 {acquire|release|status} ..." >&2
        exit 2
        ;;
esac
