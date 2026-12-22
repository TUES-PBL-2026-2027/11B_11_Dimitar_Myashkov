#!/bin/sh
# Keeps graph.bin in S3-compatible object storage (RustFS locally; S3 or Spaces in the cloud) and
# copies it where the API reads it. Runs in the amazon/aws-cli image.
#   upload: /output/graph.bin (fresh from the importer) → bucket
#   fetch:  bucket → /graph/graph.bin; seeds the bucket from /seed/graph.bin if it is still empty
set -eu
s3() { aws --endpoint-url "$STORAGE_URL" "$@"; }
object="s3://$GRAPH_BUCKET/graph.bin"

# Wait for the storage server (it has no health check of its own in Compose).
tries=0
until s3 s3 ls >/dev/null 2>&1; do
  tries=$((tries + 1))
  if [ "$tries" -ge 30 ]; then
    echo "Object storage at $STORAGE_URL does not answer" >&2
    exit 1
  fi
  sleep 2
done
s3 s3api head-bucket --bucket "$GRAPH_BUCKET" >/dev/null 2>&1 || s3 s3 mb "s3://$GRAPH_BUCKET" >/dev/null

case "${1:-fetch}" in
  upload)
    s3 s3 cp --only-show-errors /output/graph.bin "$object"
    echo "graph.bin uploaded to $GRAPH_BUCKET"
    ;;
  fetch)
    if ! s3 s3 ls "$object" >/dev/null 2>&1; then
      if [ -f /seed/graph.bin ]; then
        echo "Bucket is empty; seeding it with data/graph.bin"
        s3 s3 cp --only-show-errors /seed/graph.bin "$object"
      else
        echo "No graph.bin in $GRAPH_BUCKET. Build it first:" >&2
        echo "  docker compose -f infra/docker-compose.yml --profile import run --rm graph-upload" >&2
        exit 1
      fi
    fi
    s3 s3 cp --only-show-errors "$object" /graph/graph.bin
    echo "graph.bin ready for the API"
    ;;
  *)
    echo "usage: graph-storage.sh upload|fetch" >&2
    exit 2
    ;;
esac
