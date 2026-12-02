FROM node:20-alpine AS build

WORKDIR /app

COPY package.json ./
RUN npm install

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
