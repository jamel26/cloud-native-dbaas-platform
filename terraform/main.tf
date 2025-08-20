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

/*
  ❌ No kubernetes_namespace here.
  Namespace is ensured/created by the backend. Multiple instances can share it safely.
*/

locals {
  db_image = (
  var.db_type == "postgresql" ? "postgres:${var.image_tag}" :
  var.db_type == "mysql"      ? "mysql:${var.image_tag}" :
  var.db_type == "mongodb"    ? "mongo:${var.image_tag}"  :
  ""
  )

  db_user_env = (
  var.db_type == "postgresql" ? "POSTGRES_USER" :
  var.db_type == "mysql"      ? "MYSQL_USER" :
  var.db_type == "mongodb"    ? "MONGO_INITDB_ROOT_USERNAME" :
  ""
  )

  db_password_env = (
  var.db_type == "postgresql" ? "POSTGRES_PASSWORD" :
  var.db_type == "mysql"      ? "MYSQL_PASSWORD" :
  var.db_type == "mongodb"    ? "MONGO_INITDB_ROOT_PASSWORD" :
  ""
  )

  db_name_env = (
  var.db_type == "postgresql" ? "POSTGRES_DB" :
  var.db_type == "mysql"      ? "MYSQL_DATABASE" :
  var.db_type == "mongodb"    ? "MONGO_INITDB_DATABASE" :
  ""
  )

  db_port = (
  var.db_type == "postgresql" ? 5432 :
  var.db_type == "mysql"      ? 3306 :
  var.db_type == "mongodb"    ? 27017 :
  0
  )

  db_mount_path = (
  var.db_type == "postgresql" ? "/var/lib/postgresql/data" :
  var.db_type == "mysql"      ? "/var/lib/mysql" :
  var.db_type == "mongodb"    ? "/data/db" :
  "/data"
  )

  # ✅ Enforce max connections via real server args (works for official images)
  db_args = (
  var.db_type == "postgresql" ? [
    "-c", "max_connections=${var.db_max_connections}",
    "-c", "superuser_reserved_connections=3"
  ] :
  var.db_type == "mysql" ? [
    "--max_connections=${var.db_max_connections}"
  ] :
  []
  )
}

# -----------------------------
# Deployment
# -----------------------------
resource "kubernetes_deployment" "db" {
  metadata {
    name      = var.db_name
    namespace = var.namespace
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
          name  = var.db_name
          image = local.db_image

          # Core credentials & database name
          env {
            name  = local.db_user_env
            value = var.db_username
          }

          env {
            name  = local.db_password_env
            value = var.db_password
          }

          env {
            name  = local.db_name_env
            value = var.db_name
          }

          # MySQL needs a root password to start the official image
          dynamic "env" {
            for_each = var.db_type == "mysql" ? [1] : []
            content {
              name  = "MYSQL_ROOT_PASSWORD"
              value = "rootpass"
            }
          }

          # ✅ Apply max connections using server args
          args = local.db_args

          port {
            container_port = local.db_port
          }

          volume_mount {
            name       = "db-storage"
            mount_path = local.db_mount_path
          }
        }

        volume {
          name = "db-storage"

          persistent_volume_claim {
            claim_name = "${var.db_name}-pvc"
          }
        }
      }
    }
  }
}

# -----------------------------
# PVC
# -----------------------------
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

# -----------------------------
# Service
# -----------------------------
resource "kubernetes_service" "db" {
  metadata {
    name      = var.db_name
    namespace = var.namespace
  }

  spec {
    selector = {
      app = var.db_name
    }

    port {
      protocol    = "TCP"
      port        = local.db_port
      target_port = local.db_port
    }

    type = var.expose_external ? "NodePort" : "ClusterIP"
  }
}

# -----------------------------
# NetworkPolicy (only if firewall_ip provided)
# -----------------------------
resource "kubernetes_network_policy" "db_firewall" {
  count = length(var.firewall_ip) > 0 ? 1 : 0

  metadata {
    name      = "${var.db_name}-firewall"
    namespace = var.namespace
  }

  spec {
    pod_selector {
      match_labels = {
        app = var.db_name
      }
    }

    policy_types = ["Ingress"]

    ingress {
      dynamic "from" {
        for_each = var.firewall_ip
        content {
          ip_block {
            cidr = from.value
          }
        }
      }

      ports {
        protocol = "TCP"
        port     = local.db_port
      }
    }
  }
}
