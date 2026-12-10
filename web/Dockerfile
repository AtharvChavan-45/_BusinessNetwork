# syntax=docker/dockerfile:1
# Next.js standalone build. NEXT_PUBLIC_API_URL is baked in at build time: it is the API URL *as seen by the browser*.
FROM node:24-alpine AS deps
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund

FROM node:24-alpine AS build
WORKDIR /app
ARG NEXT_PUBLIC_API_URL=http://localhost:8080
ARG NEXT_PUBLIC_SHOW_DEMO_LOGINS=true
ENV NEXT_PUBLIC_API_URL=$NEXT_PUBLIC_API_URL NEXT_PUBLIC_SHOW_DEMO_LOGINS=$NEXT_PUBLIC_SHOW_DEMO_LOGINS NEXT_TELEMETRY_DISABLED=1
COPY --from=deps /app/node_modules ./node_modules
COPY . .
RUN npm run build

FROM node:24-alpine
WORKDIR /app
ENV NODE_ENV=production NEXT_TELEMETRY_DISABLED=1 PORT=3000 HOSTNAME=0.0.0.0
RUN addgroup -S fbn && adduser -S fbn -G fbn
COPY --from=build --chown=fbn:fbn /app/.next/standalone ./
COPY --from=build --chown=fbn:fbn /app/.next/static ./.next/static
COPY --from=build --chown=fbn:fbn /app/public ./public
USER fbn
EXPOSE 3000
CMD ["node", "server.js"]
