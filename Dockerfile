
FROM eclipse-temurin:17-jdk

WORKDIR /app

COPY src/ ./src/
COPY lib/mysql-connector-j-26.10.0.jar ./lib/

RUN javac -cp "lib/mysql-connector-j-26.10.0.jar" \
    -d out src/*.java

CMD ["java", "-cp", "out:lib/mysql-connector-j-26.10.0.jar", "RetailBillingSystem"]
