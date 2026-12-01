# --- Build stage: install deps (better-sqlite3 needs native compile) ---
FROM node:20-alpine AS builder

RUN apk add --no-cache python3 make g++

WORKDIR /app
COPY package.json package-lock.json* ./
RUN npm install --omit=dev

# --- Runtime stage: slim image without build tools ---
FROM node:20-alpine

WORKDIR /app
COPY --from=builder /app/node_modules ./node_modules
COPY . .

ENV NODE_ENV=production
ENV DB_DIR=/data
ENV PORT=8080

VOLUME ["/data"]
EXPOSE 8080

# Drop to non-root user
RUN addgroup -S app && adduser -S app -G app \
  && mkdir -p /data && chown -R app:app /data /app
USER app

CMD ["node", "index.js"]
