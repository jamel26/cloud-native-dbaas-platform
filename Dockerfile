FROM openjdk:17-jdk-slim

# Install prerequisites
RUN apt-get update && \
    apt-get install -y --no-install-recommends \
      wget unzip curl gnupg ca-certificates && \
    rm -rf /var/lib/apt/lists/*

# Install Terraform
ARG TERRAFORM_VERSION=1.5.0
RUN wget -O /tmp/terraform.zip \
      https://releases.hashicorp.com/terraform/${TERRAFORM_VERSION}/terraform_${TERRAFORM_VERSION}_linux_amd64.zip && \
    unzip /tmp/terraform.zip && \
    mv terraform /usr/local/bin/ && \
    chmod +x /usr/local/bin/terraform && \
    terraform version && \
    rm /tmp/terraform.zip

# Install kubectl
RUN curl -LO "https://dl.k8s.io/release/$(curl -L -s https://dl.k8s.io/release/stable.txt)/bin/linux/amd64/kubectl" && \
    chmod +x kubectl && \
    mv kubectl /usr/local/bin/ && \
    kubectl version --client=true

# Create non-root user and app directories
RUN useradd -m -s /bin/bash appuser && \
    mkdir -p /app/terraform/instances /app/kubeconfig && \
    chown -R appuser:appuser /app

# Switch to appuser
USER appuser
WORKDIR /app

# Copy Terraform configs (base .tf files)
COPY --chown=appuser:appuser terraform/ /app/terraform/

# Copy Spring Boot JAR
COPY --chown=appuser:appuser target/cloudDBplatform-*.jar /app/app.jar

# Expose port & set KUBECONFIG
EXPOSE 8087
ENV KUBECONFIG=/app/kubeconfig/config

# Run application
ENTRYPOINT ["java", "-jar", "/app/app.jar"]