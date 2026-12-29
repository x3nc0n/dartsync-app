# The DartSync venue server: the web app, the dashboard and the API in one small image.
FROM node:24-alpine AS build
WORKDIR /app
COPY package.json pnpm-lock.yaml ./
RUN npm install -g pnpm@10.34.1 && pnpm install --frozen-lockfile
COPY . .
RUN pnpm build && pnpm build:server

FROM node:24-alpine
ENV NODE_ENV=production PORT=8080 DATA_DIR=/data
WORKDIR /app
COPY --from=build /app/out-server ./
COPY --from=build /app/out ./web
RUN mkdir /data && chown node:node /data
ENV WEB_DIR=/app/web ADMIN_DIR=/app/admin
USER node
VOLUME /data
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s CMD wget -qO /dev/null http://127.0.0.1:${PORT}/api/v1/health || exit 1
CMD ["node", "main.js"]
