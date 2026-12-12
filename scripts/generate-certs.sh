#!/usr/bin/env bash
# Creates the certificates for local TLS in certs/ (git-ignored: private keys must never be committed).
#
#   ./scripts/generate-certs.sh
#
# A local certificate authority (CA) signs one certificate per service. Re-running keeps the CA, so a CA your browser
# already trusts stays trusted, and renews the other certificates. Delete certs/ to start again from scratch.
# Needs OpenSSL 3 (included with Git for Windows).
set -euo pipefail
export MSYS_NO_PATHCONV=1 # Git Bash: don't turn "/CN=..." into a Windows path
# Other software sometimes points OPENSSL_CONF at a missing file; OpenSSL's own defaults are all this needs
unset OPENSSL_CONF

cd "$(dirname "$0")/.."
mkdir -p certs
cd certs

DAYS=397 # certificates: just over a year, the most browsers accept

if [[ ! -f ca.key ]]; then
  echo "Creating the local certificate authority"
  openssl genpkey -algorithm EC -pkeyopt ec_paramgen_curve:P-256 -out ca.key 2>/dev/null
  openssl req -x509 -new -key ca.key -sha256 -days 3650 -subj "/CN=my-transaction-api local CA" \
    -addext "basicConstraints=critical,CA:TRUE,pathlen:0" \
    -addext "keyUsage=critical,keyCertSign,cRLSign" \
    -out ca.crt
fi

# issue <name> <common name> <subject alternative names>
# Writes <name>.key (PKCS#8), <name>.crt (the certificate and the CA) and <name>.pem (both, for Kafka).
issue() {
  local name=$1 cn=$2 san=$3
  echo "Creating $name.crt for $cn"
  openssl genpkey -algorithm EC -pkeyopt ec_paramgen_curve:P-256 -out "$name.key" 2>/dev/null
  openssl req -new -key "$name.key" -subj "/CN=$cn" -out "$name.csr"
  cat > "$name.ext" <<EXT
basicConstraints=critical,CA:FALSE
keyUsage=critical,digitalSignature
extendedKeyUsage=serverAuth,clientAuth
subjectAltName=$san
EXT
  openssl x509 -req -in "$name.csr" -CA ca.crt -CAkey ca.key -CAcreateserial -sha256 -days "$DAYS" \
    -extfile "$name.ext" -out "$name.leaf.crt" 2>/dev/null
  cat "$name.leaf.crt" ca.crt > "$name.crt"
  cat "$name.key" "$name.crt" > "$name.pem"
  rm "$name.csr" "$name.ext" "$name.leaf.crt"
}

# Servers: the names they are reached by, from your machine (localhost) and from other containers
issue app "localhost" "DNS:localhost,IP:127.0.0.1"
issue keycloak "localhost" "DNS:localhost,DNS:keycloak,IP:127.0.0.1"
issue postgres "localhost" "DNS:localhost,DNS:postgres,IP:127.0.0.1"
issue kafka "kafka" "DNS:localhost,DNS:kafka,IP:127.0.0.1"
# Kafka clients prove who they are with these (mutual TLS)
issue app-kafka-client "my-transaction-api" "DNS:my-transaction-api"
issue kafka-ui "kafka-ui" "DNS:kafka-ui"

# Containers run as other users: let them read the files
chmod 644 ./*.crt ./*.key ./*.pem
rm -f ca.srl

cat <<DONE

Certificates are in certs/. So your browser trusts https://localhost:8443 (the app) and https://localhost:8543
(Keycloak), trust the local CA once for your Windows user (Chrome and Edge use this; Firefox has its own list):

  certutil -user -addstore Root certs\\ca.crt

Then recreate the containers so they pick the certificates up:  docker compose up -d --force-recreate
DONE
