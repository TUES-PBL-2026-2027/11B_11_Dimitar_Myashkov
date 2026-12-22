#!/usr/bin/env bash
# Creates the local k3d cluster (once), its Secret from infra/.env and deploys VeloRoute.
# Run from anywhere:  infra/k8s-up.sh [TAG]     (TAG as for k8s-deploy.sh, default: local)
# Another env file:   ENV_FILE=path infra/k8s-up.sh
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
env_file="${ENV_FILE:-$root/infra/.env}"
cluster=veloroute
context="k3d-$cluster"
keys='POSTGRES_PASSWORD|STORAGE_USER|STORAGE_PASSWORD|VELOROUTE_JWT_SECRET'

[ -f "$env_file" ] || { echo "Missing $env_file: copy infra/.env.example and choose passwords" >&2; exit 2; }
[ "$(grep -cE "^($keys)=." "$env_file")" -eq 4 ] || { echo "$env_file needs values for: ${keys//|/ }" >&2; exit 2; }
if grep -qE "^($keys)=change-me" "$env_file"; then
  echo "$env_file still has example passwords" >&2
  exit 2
fi
[ -f "$root/data/graph.bin" ] || { echo "Missing data/graph.bin (see README, Getting started)" >&2; exit 2; }

if ! k3d cluster list "$cluster" >/dev/null 2>&1; then
  k3d cluster create "$cluster" \
    --api-port 127.0.0.1:6445 \
    --port "127.0.0.1:8081:80@loadbalancer" \
    --volume "$root/data:/seed@server:0" \
    --wait
else
  k3d cluster start "$cluster"   # after "k3d cluster stop" or a reboot; harmless if it runs
fi

kubectl --context "$context" apply -f "$root/infra/k8s/namespace.yaml"
kubectl --context "$context" -n veloroute create secret generic veloroute-secrets \
  --from-env-file=<(grep -E "^($keys)=" "$env_file") --dry-run=client -o yaml |
  kubectl --context "$context" apply -f -

"$root/infra/k8s-deploy.sh" "${1:-local}"
echo "VeloRoute: http://localhost:8081"
