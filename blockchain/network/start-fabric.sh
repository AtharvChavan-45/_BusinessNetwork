#!/usr/bin/env bash
# Starts a local Hyperledger Fabric 2.5 test network (arm64-compatible images), creates the channel and deploys the
# fbnaudit chaincode, then writes blockchain/network/fabric.env for the backend.
#
# Requirements: Docker Desktop running, curl, ~3 GB free disk. Downloads fabric-samples + binaries on first run.
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$HERE/.." && pwd)"
WORK="$HERE/.fabric"
CHANNEL="${FABRIC_CHANNEL:-fbnchannel}"
CC_NAME="${FABRIC_CHAINCODE:-fbnaudit}"
FABRIC_VERSION="${FABRIC_VERSION:-2.5.12}"
CA_VERSION="${FABRIC_CA_VERSION:-1.5.15}"

mkdir -p "$WORK"
cd "$WORK"
if [ ! -d fabric-samples ]; then
  echo ">> Downloading Fabric samples, binaries and images ($FABRIC_VERSION)"
  curl -sSLO https://raw.githubusercontent.com/hyperledger/fabric/main/scripts/install-fabric.sh
  chmod +x install-fabric.sh
  ./install-fabric.sh --fabric-version "$FABRIC_VERSION" --ca-version "$CA_VERSION" docker samples binary
fi

# Vendor Go dependencies (the peer builds Go chaincode offline). Uses local Go if present, otherwise a container.
echo ">> Vendoring chaincode dependencies"
if command -v go >/dev/null 2>&1; then
  (cd "$ROOT/chaincode/fbnaudit" && GO111MODULE=on go mod tidy && go mod vendor)
else
  docker run --rm -v "$ROOT/chaincode/fbnaudit":/src -w /src golang:1.24-alpine sh -c "go mod tidy && go mod vendor"
fi

export PATH="$WORK/fabric-samples/bin:$PATH"
cd "$WORK/fabric-samples/test-network"
./network.sh down >/dev/null 2>&1 || true
echo ">> Starting network and creating channel $CHANNEL"
./network.sh up createChannel -c "$CHANNEL" -ca
echo ">> Deploying chaincode $CC_NAME"
./network.sh deployCC -c "$CHANNEL" -ccn "$CC_NAME" -ccp "$ROOT/chaincode/fbnaudit" -ccl go

ORG="$WORK/fabric-samples/test-network/organizations/peerOrganizations/org1.example.com"
CERT="$(ls "$ORG/users/User1@org1.example.com/msp/signcerts/"*.pem | head -1)"
cat > "$HERE/fabric.env" <<ENV
BLOCKCHAIN_MODE=fabric
FABRIC_CHANNEL=$CHANNEL
FABRIC_CHAINCODE=$CC_NAME
FABRIC_MSP_ID=Org1MSP
FABRIC_PEER_ENDPOINT=localhost:7051
FABRIC_PEER_HOST_ALIAS=peer0.org1.example.com
FABRIC_TLS_CERT_PATH=$ORG/peers/peer0.org1.example.com/tls/ca.crt
FABRIC_CERT_PATH=$CERT
FABRIC_KEY_DIR=$ORG/users/User1@org1.example.com/msp/keystore
ENV
echo ">> Fabric is up. Backend settings written to $HERE/fabric.env"
echo "   Start the backend with:  set -a; source $HERE/fabric.env; set +a; ./mvnw spring-boot:run"
