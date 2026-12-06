FROM node:26.14.0-alpine AS build

WORKDIR /app

RUN node --version && npm --version

# Copy the lockfile and use `npm ci` so the image builds the exact dependency graph
# the repo tested. `npm install` without a lockfile resolved whatever npm published
# latest (for example rollup@4.70.0) and broke the stack build on an upstream 404.
COPY package.json package-lock.json ./
RUN npm ci

COPY . .
RUN npm run build

FROM nginxinc/nginx-unprivileged:1.25-alpine

COPY --from=build /app/dist /usr/share/nginx/html
COPY nginx.conf /etc/nginx/conf.d/default.conf

EXPOSE 8080

# The unprivileged base image already runs as UID 101; declare it explicitly so the
# runtime identity is visible to scanners and to anyone reading this file.
USER 101

CMD ["nginx", "-g", "daemon off;"]
