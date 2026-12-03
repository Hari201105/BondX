# syntax=docker/dockerfile:1

FROM eclipse-temurin:21.0.5_11-jdk-jammy@sha256:021c3f5ab987cc52ec7f76e332e2e0c621bc4bf9376eaeff486c12ee9fb83acc AS builder
WORKDIR /build

COPY mvnw pom.xml ./
COPY .mvn ./.mvn
RUN sed -i 's/\r$//' mvnw && chmod +x mvnw && ./mvnw -B dependency:go-offline

COPY src ./src
COPY samples ./samples
RUN ./mvnw -B package

FROM eclipse-temurin:21.0.5_11-jre-jammy@sha256:ebeb51a2a147be42b7d42342fecbeb2d9cb764f7742054024ac9a17bc1c8a21b AS runtime
RUN groupadd -r bondx && useradd -r -g bondx bondx
WORKDIR /app

COPY --from=builder /build/target/bondx.jar /app/bondx.jar
COPY samples /app/samples
RUN mkdir -p /app/output && chown -R bondx:bondx /app

USER bondx

ENTRYPOINT ["java", "-jar", "/app/bondx.jar"]
CMD ["--input", "/app/samples/portfolio.json", "--output", "/app/output/results.json"]
