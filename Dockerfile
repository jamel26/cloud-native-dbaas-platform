FROM openjdk:17-jdk-slim
RUN apt-get update && apt-get install -y wget unzip curl && \
    wget https://releases.hashicorp.com/terraform/1.10.0/terraform_1.10.0_linux_amd64.zip && \
    unzip terraform_1.10.0_linux_amd64.zip && \
    mv terraform /usr/local/bin/ && \
    chmod +x /usr/local/bin/terraform && \
    terraform --version && \
    wget https://dl.k8s.io/release/v1.28.0/bin/linux/amd64/kubectl && \
    chmod +x kubectl && \
    mv kubectl /usr/local/bin/ && \
    apt-get clean && \
    rm -rf /var/lib/apt/lists/* terraform_1.10.0_linux_amd64.zip
WORKDIR /app
COPY target/cloudDBplatform-0.0.1-SNAPSHOT.jar app.jar
COPY terraform/ /app/terraform/
RUN mkdir -p /app/terraform/instances && \
    chmod -R 755 /app/terraform && \
    chmod -R 755 /app/terraform/instances && \
    ls -ld /app/terraform/instances || exit 1 && \
    mkdir -p /app/kubeconfig && \
    chmod 755 /app/kubeconfig && \
    ls -l /app/terraform/main.tf /app/terraform/variables.tf /app/terraform/outputs.tf || echo "Warning: Terraform files missing"
ENV KUBECONFIG=/app/kubeconfig/config
EXPOSE 8087
ENTRYPOINT ["java", "-jar", "app.jar"]