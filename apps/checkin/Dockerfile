FROM node:22-bookworm-slim@sha256:bb1bfa8eeb0ecbb463fc52f1b689d147b73f53cc57ab6cf0d22eb27504e27070 AS build
WORKDIR /src
ENV NEXT_TELEMETRY_DISABLED=1
COPY . .
RUN corepack pnpm install --frozen-lockfile && \
    corepack pnpm --filter checkin build && \
    mkdir -p apps/checkin/public

FROM node:22-bookworm-slim@sha256:bb1bfa8eeb0ecbb463fc52f1b689d147b73f53cc57ab6cf0d22eb27504e27070
WORKDIR /app
# PM-012: standalone only needs Node. Remove package managers and their bundled dependencies.
RUN rm -rf /usr/local/lib/node_modules/npm /usr/local/lib/node_modules/corepack /opt/yarn-* && \
    rm -f /usr/local/bin/npm /usr/local/bin/npx /usr/local/bin/corepack /usr/local/bin/yarn /usr/local/bin/yarnpkg && \
    for tool in npm npx corepack yarn yarnpkg; do if command -v "$tool"; then exit 1; fi; done
ENV NODE_ENV=production NEXT_TELEMETRY_DISABLED=1 HOSTNAME=0.0.0.0 PORT=3000
COPY --from=build /src/apps/checkin/.next/standalone/ ./
COPY --from=build /src/apps/checkin/.next/static/ ./apps/checkin/.next/static/
COPY --from=build /src/apps/checkin/public/ ./apps/checkin/public/
RUN rm -rf apps/checkin/.next/cache && ln -s /tmp apps/checkin/.next/cache
ARG GIT_SHA
ARG CREATED
LABEL org.opencontainers.image.revision=$GIT_SHA \
      org.opencontainers.image.source="https://github.com/hungtd92/ticketbox-clone" \
      org.opencontainers.image.created=$CREATED
ENV APP_VERSION=$GIT_SHA
USER 10001:10001
EXPOSE 3000
CMD ["node", "apps/checkin/server.js"]
