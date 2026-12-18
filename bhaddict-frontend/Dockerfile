FROM node:24-bookworm-slim AS build
WORKDIR /app
ARG APP
ENV NEXT_TELEMETRY_DISABLED=1
COPY . .
RUN case "$APP" in storefront|admin) ;; *) exit 1 ;; esac \
    && npm ci \
    && npm run build -w "@bhaddict/$APP" \
    && npm prune --omit=dev

FROM node:24-bookworm-slim
WORKDIR /app
ARG APP
ENV NODE_ENV=production NEXT_TELEMETRY_DISABLED=1 BHADDICT_APP=$APP
COPY --from=build --chown=node:node /app /app
USER node
EXPOSE 3000 3001
CMD ["sh", "-c", "exec npm run start -w \"@bhaddict/$BHADDICT_APP\""]
