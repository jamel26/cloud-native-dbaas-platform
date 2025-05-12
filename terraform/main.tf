terraform {
  required_providers {
    kubernetes = {
      source  = "hashicorp/kubernetes"
      version = "~> 2.22"
    }
  }
}

provider "kubernetes" {
  config_path = "/app/kubeconfig/config"
}

resource "kubernetes_deployment" "db" {
  metadata {
    name      = var.db_name
    namespace = var.namespace
  }
  spec {
    replicas = var.replica_count
    selector {
      match_labels = { app = var.db_name }
    }
    template {
      metadata {
        labels = { app = var.db_name }
      }
      spec {
        container {
          image = var.db_type == "postgresql" ? "postgres:${var.image_tag}" : "mysql:${var.image_tag}"
          name  = var.db_name
          env {
            name  = var.db_type == "postgresql" ? "POSTGRES_USER" : "MYSQL_USER"
            value = var.db_username
          }
          env {
            name  = var.db_type == "postgresql" ? "POSTGRES_PASSWORD" : "MYSQL_PASSWORD"
            value = var.db_password
          }
          env {
            name  = var.db_type == "postgresql" ? "POSTGRES_DB" : "MYSQL_DATABASE"
            value = var.db_name
          }
          port {
            container_port = var.db_type == "postgresql" ? 5432 : 3306
          }
        }
      }
    }
  }
}

resource "kubernetes_service" "db" {
  metadata {
    name      = var.db_name
    namespace = var.namespace
  }
  spec {
    selector = { app = var.db_name }
    port {
      protocol    = "TCP"
      port        = var.db_type == "postgresql" ? 5432 : 3306
      target_port = var.db_type == "postgresql" ? 5432 : 3306
    }
    type = var.expose_external ? "NodePort" : "ClusterIP"
  }
}

resource "kubernetes_persistent_volume_claim" "db_pvc" {
  metadata {
    name      = "${var.db_name}-pvc"
    namespace = var.namespace
  }
  spec {
    access_modes = ["ReadWriteOnce"]
    resources {
      requests = {
        storage = "${var.storage_size}Gi"
      }
    }
    storage_class_name = var.storage_class
  }
}