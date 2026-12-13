FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY backend/pom.xml ./pom.xml
COPY backend/config ./config
RUN mvn -B -q dependency:go-offline
COPY backend/src ./src
RUN mvn -B -q package -DskipTests

FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S app && adduser -S app -G app
WORKDIR /app
COPY --from=build /build/target/marketplace-backend-*.jar app.jar
RUN mkdir -p /data/media && chown -R app:app /data/media
USER app
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
