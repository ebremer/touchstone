#!/bin/sh
# Starts the SAI-JS data server (its CSS fork with SAI's components), configured from the environment
# (../README.md). Anonymous only: CSS's allow-all authorization, no accounts over the web.
#
#   LWS_PUBLIC_URL   the public base URL, e.g. https://host.example/targets/sai. The storage is the pod
#                    LWS_PUBLIC_URL/<SAI_POD>/.
#   SAI_POD          the pod's name (default touchstone).
set -eu
: "${LWS_PUBLIC_URL:?LWS_PUBLIC_URL must be the public base URL, e.g. https://host.example/targets/sai}"
pod=${SAI_POD:-touchstone}
mkdir -p /data/files
seed=
if [ ! -d "/data/files/$pod" ]; then
  if [ ! -f /data/seed.json ]; then
    umask 077
    password=$(node -e 'console.log(require("crypto").randomBytes(24).toString("base64url"))')
    printf '[{"email": "%s", "password": "%s", "pods": [{"name": "%s"}]}]\n' \
      "touchstone@sai.invalid" "$password" "$pod" > /data/seed.json
    umask 022
  fi
  seed="--seedConfig /data/seed.json"
fi
# shellcheck disable=SC2086
exec node node_modules/@solid/community-server/bin/server.js --config sai-target.json --mainModulePath /sai \
  --rootFilePath /data/files --baseUrl "${LWS_PUBLIC_URL%/}/" --port 8080 $seed \
  --loggingLevel "${SAI_LOGGING_LEVEL:-info}" --workers 1
