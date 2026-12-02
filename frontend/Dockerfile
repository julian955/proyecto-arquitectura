FROM node:22-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
ARG VITE_DEMO_MODE=true
ENV VITE_DEMO_MODE=${VITE_DEMO_MODE}
RUN npm run build

FROM nginx:1.27-alpine
ENV PORT=80 GATEWAY_SCHEME=http GATEWAY_UPSTREAM=gateway:8080 NGINX_ENVSUBST_FILTER="^(PORT|GATEWAY_UPSTREAM|GATEWAY_SCHEME)$"
COPY nginx.conf /etc/nginx/templates/default.conf.template
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
