# Build stage
FROM eclipse-temurin:21-jdk AS build

WORKDIR /app

COPY apps/api/.mvn/ .mvn

COPY apps/api/mvnw apps/api/pom.xml ./

RUN chmod +x mvnw

RUN ./mvnw dependency:go-offline

COPY apps/api/src ./src

RUN ./mvnw clean package -DskipTests

# Run stage
FROM eclipse-temurin:21-jre

WORKDIR /app

COPY --from=build /app/target/*.jar app.jar

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "app.jar"]