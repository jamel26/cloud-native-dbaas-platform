FROM openjdk:17-jdk-slim
RUN apt-get update && apt-get install -y wget unzip && \
    wget https://releases.hashicorp.com/terraform/1.9.7/terraform_1.9.7_linux_amd64.zip && \
    unzip terraform_${TERRAFORM_VERSION}_linux_amd64.zip && \
    mv terraform /usr/local/bin/ && \
    rm terraform_${TERRAFORM_VERSION}_linux_amd64.zip && \
    apt-get clean &&\
    rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY target/cloudDBplatform-0.0.1-SNAPSHOT.jar app.jar
COPY terraform/ /app/terraform/
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]