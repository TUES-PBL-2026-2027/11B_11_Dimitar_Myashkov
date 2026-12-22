#!/usr/bin/env bash
# Deploys VeloRoute to the k3d cluster made by k8s-up.sh and waits for the rolling update.
#   infra/k8s-deploy.sh local   # build the images here and load them into the cluster
#   infra/k8s-deploy.sh <tag>   # the images CI pushed to ghcr.io (tag = short commit)
# Private images: set GHCR_USER and GHCR_TOKEN to store a pull secret in the cluster.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
tag="${1:?usage: k8s-deploy.sh local|<tag>}"
cluster=veloroute
registry=ghcr.io/tues-pbl-2026-2027
k() { kubectl --context "k3d-$cluster" -n veloroute "$@"; }

if [ "$tag" = local ]; then
  # A new tag per build, so that the Deployments see a change and roll their Pods.
  tag="local-$(date +%Y%m%d%H%M%S)"
  images=()
  for pair in api:backend frontend:web importer:importer; do
    image="$registry/veloroute-${pair%%:*}:$tag"
    docker build -q -f "$root/${pair##*:}/Dockerfile" -t "$image" "$root"
    images+=("$image")
  done
  k3d image import -c "$cluster" "${images[@]}"
elif [ -n "${GHCR_TOKEN:-}" ]; then
  k create secret docker-registry ghcr-pull --docker-server=ghcr.io \
    --docker-username="${GHCR_USER:?set GHCR_USER}" --docker-password="$GHCR_TOKEN" \
    --dry-run=client -o yaml | k apply -f -
fi

kubectl kustomize "$root/infra" |
  sed -E "s#(image: $registry/veloroute-[a-z]+):latest#\1:$tag#" |
  kubectl --context "k3d-$cluster" apply -f -

k rollout status statefulset/db --timeout=300s
for name in storage api frontend; do
  k rollout status "deployment/$name" --timeout=300s
done
k get pods -o wide
