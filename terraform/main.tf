terraform {
  required_providers {
    kubernetes = {
      source  = "hashicorp/kubernetes"
      version = "~> 2.23"
    }
  }
}

provider "kubernetes" {
  config_path = "/home/jamel/.kube/config"
}

resource "kubernetes_persistent_volume_claim" "db_pvc" {
  metadata {
    name      = "${var.db_name}-pvc"
    namespace = "default"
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

resource "kubernetes_deployment" "db" {
  metadata {
    name      = var.db_name
    namespace = "default"
    labels = {
      app = var.db_name
    }
  }
  spec {
    replicas = var.replica_count
    selector {
      match_labels = {
        app = var.db_name
      }
    }
    template {
      metadata {
        labels = {
          app = var.db_name
        }
      }
      spec {
        container {
          image = "${var.db_type == "MYSQL" ? "mysql:8.0" : "postgres:15"}"
          name  = var.db_name
          env {
            name  = "${var.db_type == "MYSQL" ? "MYSQL_ROOT_PASSWORD" : "POSTGRES_PASSWORD"}"
            value = var.db_password
          }
          env {
            name  = "${var.db_type == "MYSQL" ? "MYSQL_USER" : "POSTGRES_USER"}"
            value = var.db_username
          }
          env {
            name  = "${var.db_type == "MYSQL" ? "MYSQL_DATABASE" : "POSTGRES_DB"}"
            value = var.db_name
          }
          port {
            container_port = "${var.db_type == "MYSQL" ? 3306 : 5432}"
          }
          volume_mount {
            name       = "storage"
            mount_path = "/var/lib/${var.db_type == "MYSQL" ? "mysql" : "postgresql/data"}"
          }
        }
        volume {
          name = "storage"
          persistent_volume_claim {
            claim_name = "${var.db_name}-pvc"
          }
        }
        node_selector = {
          "topology.kubernetes.io/zone" = var.availability_zone != "" ? var.availability_zone : null
        }
      }
    }
  }
}

resource "kubernetes_service" "db" {
  metadata {
    name      = var.db_name
    namespace = "default"
  }
  spec {
    selector = {
      app = var.db_name
    }
    port {
      port        = "${var.db_type == "MYSQL" ? 3306 : 5432}"
      target_port = "${var.db_type == "MYSQL" ? 3306 : 5432}"
      node_port   = var.expose_external ? var.node_port : null
    }
    type = var.expose_external ? "NodePort" : "ClusterIP"
  }
}