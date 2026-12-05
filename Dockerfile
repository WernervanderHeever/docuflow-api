# ---- build ----
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src src
RUN mvn -B -q -DskipTests package

# ---- runtime ----
# Ubuntu-based JRE so Tesseract and headless LibreOffice come from the distro.
FROM eclipse-temurin:21-jre-jammy
RUN apt-get update \
 && apt-get install -y --no-install-recommends \
      tesseract-ocr tesseract-ocr-eng tesseract-ocr-afr \
      libreoffice-writer-nogui libreoffice-calc-nogui libreoffice-impress-nogui \
      fonts-dejavu-core fonts-liberation \
 && rm -rf /var/lib/apt/lists/* \
 && useradd --system --create-home --uid 10001 docuflow \
 && mkdir -p /data/blobs && chown -R docuflow /data
USER docuflow
WORKDIR /app
COPY --from=build /src/target/docuflow-api-*.jar app.jar
ENV DOCUFLOW_STORAGE_ROOT=/data/blobs \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -Djava.awt.headless=true"
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
