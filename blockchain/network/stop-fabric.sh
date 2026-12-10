#!/usr/bin/env bash
# Stops the local Fabric test network and removes its containers/volumes (ledger data is discarded).
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
TN="$HERE/.fabric/fabric-samples/test-network"
if [ -d "$TN" ]; then
  (cd "$TN" && PATH="$HERE/.fabric/fabric-samples/bin:$PATH" ./network.sh down)
fi
rm -f "$HERE/fabric.env"
echo "Fabric network stopped."
