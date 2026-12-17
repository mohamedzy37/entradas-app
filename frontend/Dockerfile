# syntax=docker/dockerfile:1
# --- Etapa 1: compilar la SPA ---
FROM node:22-alpine AS build
WORKDIR /src
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY . .
RUN npm run build

# --- Etapa 2: servir con Nginx SIN privilegios ---
# nginx-unprivileged corre como el usuario 101 y escucha en 8080/8443.
# Variante "slim": sin los modulos opcionales (XSLT, image-filter, njs, GeoIP)
# que no se usan y que arrastran libxml2, libxslt y libexpat con
# vulnerabilidades detectadas por Grype. Menos paquetes = menos superficie.
# Registro oficial actual: nginx/nginx-unprivileged. El antiguo (nginxinc/...)
# dejo de actualizarse en la 1.30.6, que tiene 5 CVE criticas (Grype).
FROM nginx/nginx-unprivileged:stable-alpine-slim

USER root
# apk upgrade: aplica los parches de seguridad ya publicados para la base.
# openssl solo para generar un certificado autofirmado si no se aporta uno.
RUN apk upgrade --no-cache \
 && apk add --no-cache openssl \
 && mkdir -p /etc/nginx/certs \
 && chown 101:101 /etc/nginx/certs \
 && rm -f /etc/nginx/conf.d/default.conf

COPY nginx/default.conf.template /etc/nginx/templates/default.conf.template
COPY nginx/security-headers.conf nginx/proxy.conf /etc/nginx/snippets/
COPY --chmod=755 nginx/05-tls-autofirmado.sh /docker-entrypoint.d/05-tls-autofirmado.sh
RUN sed -i 's/\r$//' /docker-entrypoint.d/05-tls-autofirmado.sh

# Solo los ficheros compilados: ni codigo fuente ni node_modules.
COPY --from=build /src/dist /usr/share/nginx/html

# Valores por defecto (los sobrescribe docker-compose).
ENV HTTPS_PORT=443 \
    AUTH_RATE_LIMIT=10r/m \
    API_RATE_LIMIT=20r/s \
    TLS_CN=localhost

USER 101
EXPOSE 8080 8443
