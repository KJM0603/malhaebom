FROM node:24-alpine AS source
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci --ignore-scripts
COPY . .
# Vite는 빌드 시점에 VITE_* 값을 번들에 구워넣는다. compose build args로 주입.
ARG VITE_KAKAO_CLIENT_ID
ENV VITE_KAKAO_CLIENT_ID=$VITE_KAKAO_CLIENT_ID

FROM source AS test
RUN npm run lint
RUN npm run build

FROM test AS build

FROM nginx:alpine
COPY --from=build /app/dist /usr/share/nginx/html
COPY nginx.conf /etc/nginx/conf.d/default.conf
EXPOSE 80
