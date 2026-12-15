# The SAI-JS data server (hackers4peace/sai-js, https://sai.js.org/) as a target server, ANONYMOUS ONLY (D-0131).
#
# SAI-JS is a TypeScript implementation of Solid Application Interoperability. Its data server is a fork of the
# Community Solid Server with LWS (elf-pavlik/CommunitySolidServer, branch lws-sai) configured with SAI's own
# components (sai-js packages/components). In SAI's deployment its storages accept only ID-JAG subject tokens from
# SAI's authorization agent (an IETF OAuth draft, not an LWS authentication suite), serve each storage on a subdomain
# over HTTPS, and keep their data in Postgres, Fuseki and S3. None of that fits a target here, so this image runs the
# same server code with SAI's LWS handler, storage description and notification components, but with data on disk,
# path-based identifiers and CSS's allow-all authorization: every request is anonymous and allowed. Touchstone tests
# it without credentials; the tests that need authentication do not apply (targetservers/README.md).
#
# Neither the fork's dist/ nor sai-components is published, so both are built from source here.
#   docker build --build-arg SAI_REF=<commit> targetservers/sai
ARG SAI_REPO=https://github.com/hackers4peace/sai-js.git
ARG SAI_REF=e99a2e2769ea3fbebc0f96860338d297edcfd26f
ARG CSS_SAI_REPO=https://github.com/elf-pavlik/CommunitySolidServer.git
# The commit sai-js's package-lock.json pins for @solid/community-server (branch lws-sai, 8.0.0-alpha.3).
ARG CSS_SAI_REF=ed9224991944483b218e8a426d12142d9c5557d3

FROM alpine/git:2.52.0 AS clone
ARG SAI_REPO
ARG SAI_REF
ARG CSS_SAI_REPO
ARG CSS_SAI_REF
RUN git init -q /sai && git -C /sai fetch -q --depth 1 "$SAI_REPO" "$SAI_REF" && git -C /sai checkout -q FETCH_HEAD \
 && rm -rf /sai/.git \
 && git init -q /css && git -C /css fetch -q --depth 1 "$CSS_SAI_REPO" "$CSS_SAI_REF" && git -C /css checkout -q FETCH_HEAD \
 && rm -rf /css/.git

# ---- the CSS fork's dist/ (npm does not run a git dependency's prepare in the workspace install) ----
FROM node:26-slim AS css
WORKDIR /css
COPY --from=clone /css/ .
RUN --mount=type=cache,target=/root/.npm npm ci --unsafe-perm --no-audit --no-fund

# ---- sai-js: install the workspace, put the fork's dist in, build sai-components and what it needs ----
FROM node:26-slim AS build
RUN apt-get update && apt-get install -y --no-install-recommends git ca-certificates && rm -rf /var/lib/apt/lists/* \
 && git config --global url."https://github.com/".insteadOf ssh://git@github.com/ \
 && git config --global url."https://github.com/".insteadOf git@github.com:
WORKDIR /sai
COPY --from=clone /sai/ .
ENV CI=true HUSKY=0
RUN --mount=type=cache,target=/root/.npm npm ci --no-audit --no-fund
COPY --from=css /css/dist ./node_modules/@solid/community-server/dist
# The fork is a devDependency of the workspace root, so nothing is pruned.
RUN npx turbo run build --filter=@hackers4peace/sai-components...

# ---- runtime ----
FROM node:26-slim
ARG SAI_REF
ARG CSS_SAI_REF
LABEL org.opencontainers.image.title="SAI-JS data server, anonymous only (LWS target server)" \
      org.opencontainers.image.source="https://github.com/hackers4peace/sai-js" \
      org.opencontainers.image.revision="${SAI_REF}" \
      org.ebremer.touchstone.css-fork-revision="${CSS_SAI_REF}"
WORKDIR /sai
COPY --from=build /sai/ ./
COPY sai-target.json ./sai-target.json
COPY --chmod=755 entrypoint.sh /usr/local/bin/entrypoint.sh
RUN mkdir -p /data && chown node:node /data
VOLUME /data
USER node
ENV NODE_ENV=production
EXPOSE 8080
ENTRYPOINT ["/usr/local/bin/entrypoint.sh"]
