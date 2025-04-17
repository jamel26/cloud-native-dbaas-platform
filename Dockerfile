# Base image with Java 17
FROM openjdk:17-jdk-slim

# Install Terraform
RUN apt-get update && apt-get install -y wget unzip && \
    wget https://releases.hashicorp.com/terraform/1.9.7/terraform_1.9.7_linux_amd64.zip && \
    unzip terraform_1.9.7_linux_amd64.zip && \
    mv terraform /usr/local/bin/ && \
    rm terraform_1.9.7_linux_amd64.zip && \
    apt-get clean

# Set working directory
WORKDIR /app

# Copy Spring Boot JAR
COPY target/clouddbplatform-0.0.1-SNAPSHOT.jar app.jar

# Copy Terraform scripts (adjust path if different)
COPY src/main/resources/terraform/ terraform/

# Expose port
EXPOSE 8080

# Run the application
ENTRYPOINT ["java", "-jar", "app.jar"]