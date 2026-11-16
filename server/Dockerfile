FROM node:22-alpine
WORKDIR /app
ENV NODE_ENV=production \
    PORT=8090 \
    DATA_DIR=/data \
    TRUST_PROXY=1
COPY package.json ./
COPY src ./src
COPY public ./public
RUN mkdir -p /data && chown node:node /data
USER node
VOLUME ["/data"]
EXPOSE 8090
HEALTHCHECK --interval=60s --timeout=5s CMD wget -qO- http://127.0.0.1:8090/healthz || exit 1
CMD ["node", "--disable-warning=ExperimentalWarning", "src/server.js"]
