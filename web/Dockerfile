# VeloRoute web client: the built site served by nginx, which also passes /api on to the API.
# Build from the repository root:  docker build -f web/Dockerfile -t veloroute-frontend .
FROM node:22-alpine AS build
WORKDIR /web
COPY web/package.json web/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY web/ ./
RUN npm run build

FROM nginx:1.28-alpine
COPY web/nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /web/dist /usr/share/nginx/html
# Run as the image's "nginx" user (101) instead of root: the pid file moves to /tmp.
RUN sed -i -e '/^user /d' -e 's#^pid .*#pid /tmp/nginx.pid;#' /etc/nginx/nginx.conf \
    && chown -R 101:101 /var/cache/nginx
USER 101
EXPOSE 8080
