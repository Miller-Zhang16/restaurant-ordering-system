# 多阶段构建：前端静态资源 + 后端可执行 jar，最终单进程对外提供服务
# 构建：docker build -t haomei .
# 运行：docker run -d -p 8080:8080 -v haomei-data:/data \
#         -e JWT_SECRET=至少32字节的密钥 -e ADMIN_PASSWORD=你的后台密码 haomei

FROM node:20-alpine AS frontend
WORKDIR /app/frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

FROM maven:3.9-eclipse-temurin-21 AS backend
WORKDIR /app
COPY backend/pom.xml backend/
RUN mvn -f backend/pom.xml -B dependency:go-offline
COPY backend/src backend/src
# 前端产物作为静态资源打入 jar，由 Spring Boot 统一提供页面与 /api
COPY --from=frontend /app/frontend/dist backend/src/main/resources/static
RUN mvn -f backend/pom.xml -B package -DskipTests

FROM eclipse-temurin:21-jre
WORKDIR /app
ENV SPRING_PROFILES_ACTIVE=prod \
    PORT=8080 \
    DB_PATH=/data/haomei.db \
    IMAGE_DIR=/data/uploads
RUN mkdir -p /data/uploads
COPY --from=backend /app/backend/target/*.jar /app/app.jar
EXPOSE 8080
VOLUME ["/data"]
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
