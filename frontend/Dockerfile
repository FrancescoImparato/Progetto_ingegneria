# ==========================================
# STAGE 1 - Compilazione React
# ==========================================

FROM node:24-alpine AS build

WORKDIR /app

# Copia configurazione dipendenze
COPY package.json package-lock.json ./

# Installazione riproducibile
RUN npm ci

# Copia codice sorgente
COPY . .

# Compilazione frontend
RUN npm run build


# ==========================================
# STAGE 2 - Server Nginx
# ==========================================

FROM nginx:stable-alpine

# Configurazione reverse proxy
COPY nginx.conf /etc/nginx/conf.d/default.conf

# Copia applicazione compilata
COPY --from=build /app/dist /usr/share/nginx/html

EXPOSE 80

CMD ["nginx", "-g", "daemon off;"]