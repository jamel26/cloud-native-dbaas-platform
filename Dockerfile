FROM openjdk:17-jdk-slim
RUN apt-get update && apt-get install -y wget unzip && \
    wget https://releases.hashicorp.com/terraform/1.9.7/terraform_1.9.7_linux_amd64.zip && \
    unzip terraform_1.9.7_linux_amd64.zip && \
    mv terraform /usr/local/bin/ && \
    rm terraform_1.9.7_linux_amd64.zip && \
    apt-get clean
WORKDIR /app
COPY cloudDBplatform/target/clouddbplatform-0.0.1-SNAPSHOT.jar app.jar
COPY terraform/ terraform/
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
