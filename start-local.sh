#!/usr/bin/env bash
# Starts 3 nodes on this machine (ids 0, 1, 2 from 'nodes' in config.properties).
# Usage: ./start-local.sh            (build first with: mvn clean package)
# Ctrl+C stops all nodes; each one saves its data/node-<id>.json on shutdown.
set -euo pipefail
cd "$(dirname "$0")"

JAR=target/kv-store.jar
NODE_COUNT=${NODE_COUNT:-3}

if [ ! -f "$JAR" ]; then
    echo "$JAR not found. Build it first: mvn clean package" >&2
    exit 1
fi

pids=()
stop_all() {
    echo "Stopping nodes..."
    for pid in "${pids[@]}"; do
        kill "$pid" 2>/dev/null || true
    done
    wait
}
trap stop_all INT TERM

for ((id = 0; id < NODE_COUNT; id++)); do
    java -jar "$JAR" --id "$id" "$@" &
    pids+=($!)
done

echo "Started $NODE_COUNT nodes (PIDs: ${pids[*]}). Press Ctrl+C to stop."
wait
