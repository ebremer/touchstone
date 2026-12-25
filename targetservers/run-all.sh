#!/usr/bin/env bash
# Run Touchstone against every target server on this machine, with nothing but Docker (README.md, "Testing them all").
#
#   targetservers/run-all.sh                    build the harness and the servers, start them, test them all, stop them
#   targetservers/run-all.sh css lwsd           only these targets
#
#   --module <m>     pass --module <m> to touchstone run (default: everything)
#   --keep           leave the servers running afterwards (the router is on a random loopback port; see the end)
#   --no-build       use the images already built
#   --no-cache       build every image from scratch, as on a machine that never built them
#   --project <p>    the compose project, network and image prefix (default lws-local), so that this set can run
#                    beside another, a deployment's included; but one run at a time (README.md)
#
# DOCKER overrides the docker command (for example DOCKER="sudo docker").
#
# The servers run in local mode (compose.local.yaml): they are at http://router:8080/targets/<name>/ on the project's
# network (or at an origin of their own, a target's TS_URL), and the harness runs there too. Its fixture host is the
# service "fixtures", in front of the harness: https://fixtures/<name>/ (a certificate from a CA made for the run,
# which the servers that use it trust) or http://fixtures:18080/<name>/, as each target's touchstone.env says. The
# servers are told to fetch from that private address, which they refuse by default. Keys made for the run (alice's,
# bob's, the SAML identity provider's, the CA's) stay in .local/<project>/; reports, the registry, a summary and a
# requirements matrix go in runs/<UTC time>/.
#
# A target that does not build, start or take its test data is left out, and the others are still tested.
#
# Exit status: 0 when every target ran and is conformant, 1 when every target ran and one is not, 2 when a target
# could not be run.
set -euo pipefail
# Git Bash on Windows: Docker needs host paths in Windows form, and container paths such as /tools left alone
# (as interop-all.sh does).
PWD_FORM=
case "$(uname -s)" in
  MINGW*|MSYS*) export MSYS_NO_PATHCONV=1; PWD_FORM=-W ;;
esac
HERE=$(cd "$(dirname "$0")" && pwd $PWD_FORM)
REPO=$(cd "$HERE/.." && pwd $PWD_FORM)
DOCKER=${DOCKER:-docker}
PROJECT=lws-local
MODULE=()
KEEP=0
BUILD=1
NOCACHE=()
TARGETS=()
while [ $# -gt 0 ]; do
  case "$1" in
    --module) MODULE=(--module "$2"); shift 2 ;;
    --keep) KEEP=1; shift ;;
    --no-build) BUILD=0; shift ;;
    --no-cache) NOCACHE=(--no-cache --pull); shift ;;
    --project) PROJECT=$2; shift 2 ;;
    -h|--help) awk 'NR > 1 && /^#/ { sub(/^# ?/, ""); print; next } NR > 1 { exit }' "$0"; exit 0 ;;
    -*) echo "unknown option $1" >&2; exit 2 ;;
    *) TARGETS+=("$1"); shift ;;
  esac
done
ALL=()
for f in "$HERE"/*/touchstone.env; do ALL+=("$(basename "$(dirname "$f")")"); done
[ ${#TARGETS[@]} -gt 0 ] || TARGETS=("${ALL[@]}")
for t in "${TARGETS[@]}"; do
  [ -f "$HERE/$t/touchstone.env" ] || { echo "no target $t (known: ${ALL[*]})" >&2; exit 2; }
done

ORIGIN=http://router:8080
HTTP_FIXTURES=http://fixtures:18080
NODE_IMAGE=node:24.21.0-trixie-slim
STATE=$HERE/.local/$PROJECT
OUT=$HERE/runs/$(date -u +%Y%m%dT%H%M%SZ)
mkdir -p "$STATE" "$OUT/reports"
log() { printf '\n== %s\n' "$*"; }
# An empty file that only its owner reads, to put secrets in: an earlier run's may have been open to others.
private() { ( umask 077; : > "$1" ); chmod 600 "$1"; }
# Every service, whatever its profile: without --profile, "down" leaves Factoidal running, with its data (D-0181).
compose() {
  $DOCKER compose --profile '*' -p "$PROJECT" -f "$HERE/compose.yaml" -f "$HERE/compose.local.yaml" --env-file "$STATE/local.env" "$@"
}
# The helper (tools/lws.mjs) in a Node.js container, on the project's network once it exists.
tool() {
  local net=none
  $DOCKER network inspect "$PROJECT" >/dev/null 2>&1 && net=$PROJECT
  $DOCKER run --rm -i --network "$net" --user "$(id -u):$(id -g)" -v "$HERE/tools:/tools:ro" -v "$STATE:/state" \
    "$NODE_IMAGE" node /tools/lws.mjs "$@"
}

# Whatever ends the script before its last line, a command that failed (set -e) or an interrupt, is a run that could not
# be made: exit 2, and never the command's own status, which can be 1. What was started stops either way (--keep).
STARTED=0
VERDICT=
finish() {
  local rc=$?
  trap - EXIT
  [ -n "$VERDICT" ] || { rc=2; echo "the run could not be made: it stopped before its end, for the reason above" >&2; }
  if [ $STARTED = 1 ]; then
    $DOCKER rm -f "$PROJECT-touchstone" >/dev/null 2>&1 || true   # the harness, when the script was interrupted
    if [ "$KEEP" = 1 ]; then
      echo "the servers keep running; stop them with: $DOCKER compose --profile '*' -p $PROJECT down -v"
    else
      compose down -v --remove-orphans >/dev/null 2>&1 || true
    fi
  fi
  exit $rc
}
trap finish EXIT
trap 'exit 2' HUP INT TERM

# The targets still in the run. Each stage leaves out those it fails for, and the others go on.
RUNNABLE=("${TARGETS[@]}")
NO_VERDICT=()
no_verdict() { NO_VERDICT+=("$1: $2"); printf 'no verdict for %s: %s\n' "$1" "$2" >&2; }
each() {   # <what it means when it fails> <command>: runs the command with each target, one after another
  local t kept=()
  for t in "${RUNNABLE[@]}"; do
    if "$2" "$t"; then kept+=("$t"); else no_verdict "$t" "$1"; fi
  done
  RUNNABLE=("${kept[@]}")
  [ ${#kept[@]} -gt 0 ] || { echo "no target is left to run against" >&2; exit 2; }
}

log "keys and settings ($STATE)"
tool keys /state
ALICE_DID=$(tool did /state/alice.jwk)
if [ ! -s "$STATE/tls/fixtures.pem" ]; then   # the run's CA, and its certificate for the name "fixtures"
  mkdir -p "$STATE/tls"
  $DOCKER run --rm --network none --user "$(id -u):$(id -g)" -v "$STATE/tls:/tls" -w /tls python:3.13-slim sh -ec '
    openssl req -x509 -newkey ec -pkeyopt ec_paramgen_curve:P-256 -nodes -keyout ca.key -out ca.pem -days 3650 \
      -subj "/CN=run-all.sh fixture CA" -addext basicConstraints=critical,CA:TRUE -addext keyUsage=critical,keyCertSign 2>/dev/null
    openssl req -newkey ec -pkeyopt ec_paramgen_curve:P-256 -nodes -keyout fixtures.key -out fixtures.csr -subj /CN=fixtures 2>/dev/null
    printf "subjectAltName=DNS:fixtures\nbasicConstraints=CA:FALSE\nkeyUsage=digitalSignature\nextendedKeyUsage=serverAuth\n" > ext
    openssl x509 -req -in fixtures.csr -CA ca.pem -CAkey ca.key -CAcreateserial -out fixtures.pem -days 825 -extfile ext 2>/dev/null
    rm -f fixtures.csr ext ca.srl'
fi
fixtures_of() { ( TARGET=$1 TS_FIXTURES=; source "$HERE/$1/touchstone.env"; echo "${TS_FIXTURES:-$HTTP_FIXTURES}/$1" ); }
# A target's URL: behind the router, unless it is tested at an origin of its own (TS_URL).
url_of() { ( TARGET=$1 TS_URL=; source "$HERE/$1/touchstone.env"; echo "${TS_URL:-$ORIGIN/targets/$1}" ); }
private "$STATE/local.env"   # it holds the database's password
{
  echo "# Written by run-all.sh: the settings of compose.yaml and compose.local.yaml for project $PROJECT."
  echo "LWS_ORIGIN=$ORIGIN"
  echo "LWS_LOCAL_STATE=$STATE"
  echo "LWS_TARGETS_BIND=127.0.0.1:"
  echo "LWS_TARGETS_NETWORK=$PROJECT"
  echo "LWS_TARGETS_IMAGE_PREFIX=$PROJECT"
  echo "LWS_REQUIRE_HTTPS=false"
  echo "LWS_DRUPAL_DB_PASSWORD=$(cat "$STATE/db-password")"
  echo "SPARQ_LWS_SAML_IDPS='$(tool samlidps "$(fixtures_of sparq-lws)/idp" /state/saml-idp.pem)'"
  for t in "${ALL[@]}"; do
    ( TARGET=$t TS_AUTH=; source "$HERE/$t/touchstone.env"
      owner=$([ "$TS_AUTH" = didkey ] && echo "$ALICE_DID" || echo "$(fixtures_of "$t")/agents/alice")
      echo "$(echo "$t" | tr 'a-z-' 'A-Z_')_OWNER=$owner" )
  done
} > "$STATE/local.env"

if [ "$BUILD" = 1 ]; then
  log "building the harness ($PROJECT/touchstone) and the servers"
  $DOCKER build -q "${NOCACHE[@]}" -t "$PROJECT/touchstone" "$REPO" >/dev/null
  compose build -q "${NOCACHE[@]}" router
  build() { compose build -q "$1"; }
  # Together, which is faster; and when that fails, one by one, from the layers already built, to see which it was.
  compose build -q "${NOCACHE[@]}" "${TARGETS[@]}" || each "its image does not build" build
fi

log "starting ${RUNNABLE[*]}"
compose down -v --remove-orphans >/dev/null 2>&1 || true
STARTED=1
compose up -d router fixtures
start() { compose up -d "$1"; }
answers() { tool wait "$(url_of "$1")/" 900; }
each "it did not start" start
each "it does not answer" answers

log "registry ($OUT/targets.yaml)"
private "$OUT/targets.yaml"   # it holds the servers' signing keys
echo "targets:" > "$OUT/targets.yaml"
# A target's entry, on stdout, once it has its keys, its token and the container the run goes in.
entry_of() {
  local t=$1
  TS_ISSUER= TS_STORAGE= TS_BASE= TS_REGISTER=baseUrl TS_WARMUP= TS_SAML=no TS_KEY_CMD=() TS_KEY_FORMAT=jwk TS_PROPERTIES=() TS_FIXTURES=
  TARGET=$t; source "$HERE/$t/touchstone.env"
  url=$(url_of "$t")
  base=$url/$TS_BASE
  fx=$(fixtures_of "$t")
  caps="${TS_CAPABILITIES:+$TS_CAPABILITIES, }ReachableFixtures"
  props=("fixtures.baseUrl: '$fx/'" "fixtures.bind: '0.0.0.0:18080'")
  if [ "$TS_AUTH" = none ]; then
    # Anonymous only (D-0131): no key and no token; the run root is made without credentials.
    token=
  elif [ "$TS_AUTH" = didkey ]; then
    props+=("didkey.jwk.alice: '$(cat "$STATE/alice.jwk")'" "didkey.jwk.bob: '$(cat "$STATE/bob.jwk")'")
    token=$(tool exchange /state/alice.jwk "$url$TS_ISSUER" "$url/$TS_STORAGE")
  else
    [ -z "$TS_WARMUP" ] || tool wait "$url/$TS_WARMUP" 60 >/dev/null
    key=$(compose exec -T "$t" "${TS_KEY_CMD[@]}" | tool key "$TS_KEY_FORMAT")
    props+=("as.signingKey: '$key'" "cidUrl.alice: '$fx/agents/alice'" "cidUrl.bob: '$fx/agents/bob'")
    token=$(tool mint "$key" "$url$TS_ISSUER" "$url/$TS_STORAGE" "$fx/agents/alice" "$fx/")
  fi
  if [ "$TS_SAML" = yes ]; then
    caps="$caps, SamlTrust"
    props+=("saml.idpKey: '$(cat "$STATE/saml-idp.jwk")'")
  fi
  props+=("${TS_PROPERTIES[@]}")
  tool ensure "$token" "$base" >&2
  # Registered by its storage, the target's run root goes where its storage description's StorageRoot service says,
  # which must then be $base; otherwise by $base itself (D-0099).
  if [ "$TS_REGISTER" = storage ]; then at="storage: '$url/$TS_STORAGE'"; else at="baseUrl: '$base'"; fi
  echo "  $t:"
  echo "    $at"
  echo "    adapter: env"
  echo "    capabilities: [$caps]"
  echo "    properties:"
  for p in "${props[@]}"; do echo "      $p"; done
}
registered=()
for t in "${RUNNABLE[@]}"; do
  # Not in an "if": there set -e would not hold inside, and a step that fails would be passed over.
  set +e
  entry=$(set -e; entry_of "$t")
  rc=$?
  set -e
  if [ $rc = 0 ]; then
    printf '%s\n' "$entry" >> "$OUT/targets.yaml"
    registered+=("$t")
  else
    no_verdict "$t" "no keys, no token or no container for its run"
  fi
done
RUNNABLE=("${registered[@]}")

# The harness reads its own fixture host back (the webhook sink), over HTTPS for some targets: it trusts the run's
# CA too, through a copy of its JDK's trust store with the CA added.
if [ ! -s "$STATE/tls/harness-truststore" ]; then
  $DOCKER run --rm --network none --user "$(id -u):$(id -g)" -v "$STATE/tls:/tls" --entrypoint sh "$PROJECT/touchstone" -c '
    cp "$JAVA_HOME/lib/security/cacerts" /tls/harness-truststore && chmod 600 /tls/harness-truststore &&
    keytool -importcert -noprompt -alias run-ca -file /tls/ca.pem -keystore /tls/harness-truststore -storepass changeit >/dev/null'
fi

status=0
for t in "${RUNNABLE[@]}"; do
  log "Touchstone against $t"
  rc=0
  $DOCKER run --rm --network "$PROJECT" --network-alias harness --name "$PROJECT-touchstone" \
    --user "$(id -u):$(id -g)" -v "$OUT:/work" -v "$STATE/tls:/tls:ro" \
    -e JAVA_TOOL_OPTIONS="-Djavax.net.ssl.trustStore=/tls/harness-truststore -Djavax.net.ssl.trustStorePassword=changeit" \
    "$PROJECT/touchstone" \
    run --target "$t" --targets /work/targets.yaml --report-dir /work/reports "${MODULE[@]}" > "$OUT/$t.log" 2>&1 || rc=$?
  grep -E 'passed, |conformant' "$OUT/$t.log" | tail -2 || true
  # 0 and 1 are verdicts, which the log then gives too: a JVM that does not start also exits with 1.
  if [ $rc -gt 1 ] || ! grep -q conformant "$OUT/$t.log"; then
    no_verdict "$t" "the run ended with exit $rc, see $OUT/$t.log"
  elif [ $rc = 1 ]; then
    status=1
  fi
done
[ ${#NO_VERDICT[@]} = 0 ] || status=2

log "summary ($OUT/summary.md)"
{
  echo "# Touchstone against the target servers, $(basename "$OUT")"
  echo
  echo "Touchstone $(git -C "$REPO" describe --always --dirty 2>/dev/null || echo '(not a git checkout)'), local mode."
  echo
  $DOCKER run --rm --network none --user "$(id -u):$(id -g)" -v "$HERE/tools:/tools:ro" -v "$OUT:/out" "$NODE_IMAGE" \
    node /tools/lws.mjs summary /out/reports
  [ ${#NO_VERDICT[@]} = 0 ] || printf '\nNo verdict:\n\n'
  for why in "${NO_VERDICT[@]}"; do echo "- $why"; done
} > "$OUT/summary.md"
cat "$OUT/summary.md"

# The requirements matrix, one column per target, as the published conformance page has it.
args=()
for dir in "$OUT"/reports/*/; do
  [ -f "$dir/run.json" ] || continue
  t=$(sed -n 's/.*"targetId" *: *"\([^"]*\)".*/\1/p' "$dir/run.json" | head -1)
  [ -n "$t" ] || continue
  name=$( (TARGET=$t; source "$HERE/$t/touchstone.env"; echo "$TS_NAME") )
  lang=$( (TARGET=$t; source "$HERE/$t/touchstone.env"; echo "$TS_LANGUAGE") )
  labels() { $DOCKER image inspect -f "{{index .Config.Labels \"org.opencontainers.image.$1\"}}" "$PROJECT/$t" 2>/dev/null; }
  version="$(labels revision | cut -c1-7)|$(labels source)"
  args+=(--server "$name" "/out/reports/$(basename "$dir")" "$version" "$lang")
done
if [ ${#args[@]} -gt 0 ]; then
  $DOCKER run --rm --network none --user "$(id -u):$(id -g)" -v "$HERE/tools:/tools:ro" -v "$OUT:/out" python:3.13-slim \
    python3 /tools/matrix.py "${args[@]}" > "$OUT/matrix.html" && echo "matrix: $OUT/matrix.html"
fi

if [ "$KEEP" = 1 ]; then
  echo "the servers are at $(compose port router 8080 | sed 's/^/router at http:\/\//')/targets/<name>/ (inside the"
  echo "network they are http://router:8080/...)"
fi
echo "results: $OUT"
VERDICT=1
exit $status
