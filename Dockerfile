FROM openjdk:17-jdk-slim

# Install dependencies
RUN apt-get update && \
    apt-get install -y --no-install-recommends \
        wget unzip curl gnupg ca-certificates && \
    rm -rf /var/lib/apt/lists/*

# Install Terraform
ARG TERRAFORM_VERSION=1.5.0
RUN wget -O /tmp/terraform.zip \
      https://releases.hashicorp.com/terraform/${TERRAFORM_VERSION}/terraform_${TERRAFORM_VERSION}_linux_amd64.zip && \
    unzip /tmp/terraform.zip -d /usr/local/bin && \
    chmod +x /usr/local/bin/terraform && \
    terraform -version && \
    rm /tmp/terraform.zip

# Install kubectl (fixed version for stability)
ENV KUBECTL_VERSION=v1.29.2
RUN curl -LO https://dl.k8s.io/release/${KUBECTL_VERSION}/bin/linux/amd64/kubectl && \
    install -o root -g root -m 0755 kubectl /usr/local/bin/kubectl && \
    kubectl version --client=true

# Create app user and directories
RUN useradd -m -s /bin/bash appuser && \
    mkdir -p /app/terraform/instances /app/kubeconfig && \
    chown -R appuser:appuser /app

# Switch to app user
USER appuser
WORKDIR /app

# Copy Terraform templates (without .tfvars)
COPY --chown=appuser:appuser terraform/ /app/terraform/

# Copy Spring Boot jar
COPY --chown=appuser:appuser target/cloudDBplatform-*.jar /app/app.jar

# Expose application port
EXPOSE 8087

# Environment variable for KUBECONFIG path
ENV KUBECONFIG=/app/kubeconfig/config

# Run the Spring Boot application
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
