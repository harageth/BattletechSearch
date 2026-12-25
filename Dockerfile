# The site's image, for Kubernetes (k8s/README.md). Build from the repo root:
#   docker build -t battletech-search .

FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY .mvn .mvn
COPY mvnw pom.xml ./
# a Windows checkout made before .gitattributes has CRLF in the wrapper, which sh can't run
RUN sed -i 's/\r$//' mvnw .mvn/wrapper/maven-wrapper.properties
COPY src/main src/main
# The tests need Docker (Testcontainers) and run in ./mvnw test, not here. Node is only for the JavaScript
# tests, so it isn't installed either.
RUN --mount=type=cache,target=/root/.m2 \
    sh mvnw -B -ntp package -Dmaven.test.skip=true -Dskip.npm -Dskip.installnodenpm \
 && java -Djarmode=tools -jar target/battletechSearch-*.jar extract --layers --launcher --destination /extracted

FROM eclipse-temurin:21-jre
WORKDIR /app
# Least-changing layers first, so a code change only replaces the last one
COPY --from=build /extracted/dependencies/ ./
COPY --from=build /extracted/spring-boot-loader/ ./
COPY --from=build /extracted/snapshot-dependencies/ ./
COPY --from=build /extracted/application/ ./
# No root, and no home directory needed
USER 10001:10001
EXPOSE 8080
# The heap follows the container's memory limit
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
