FROM quay.io/quarkus/ubi9-quarkus-mandrel-builder-image:jdk-25 AS build

COPY --from=maven:3.9-eclipse-temurin-25 /usr/share/maven /usr/share/maven
ENV PATH="/usr/share/maven/bin:${PATH}"

WORKDIR /build

COPY pom.xml .
RUN mvn -B quarkus:go-offline

COPY lombok.config .
COPY src src
RUN mvn -B package -Dnative -DskipTests

FROM quay.io/quarkus/ubi9-quarkus-micro-image:2.0

WORKDIR /work
COPY --from=build /build/target/*-runner ./application

EXPOSE 8080

ENTRYPOINT ["./application"]
