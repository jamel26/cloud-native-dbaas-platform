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

################################
# locals (robust normalization)
################################
locals {
  # --- name & namespace (lowercase, strip quotes/backslashes/apostrophes) ---
  name_input_raw = lower(trimspace(var.db_name))
  name_input     = replace(replace(replace(local.name_input_raw, "\"", ""), "\\", ""), "'","")

  ns_input_raw   = lower(trimspace(var.namespace))
  ns_input_clean = replace(replace(replace(local.ns_input_raw, "\"", ""), "\\", ""), "'","")

  # ---- db_name safe (RFC-1123-ish)
  name_step1 = replace(replace(local.name_input, " ", "-"), "_","-")
  name_step2 = replace(replace(replace(replace(replace(local.name_step1, ".", "-"), "/", "-"), ":", "-"), "--", "-"), "--", "-")
  name_fix1  = length(local.name_step2) > 0 && (startswith(local.name_step2, "-") || startswith(local.name_step2, ".")) ? "n${local.name_step2}" : local.name_step2
  name       = lower(length(local.name_fix1) > 0 && (endswith(local.name_fix1, "-") || endswith(local.name_fix1, ".")) ? "${local.name_fix1}0" : (length(local.name_fix1) == 0 ? "db" : local.name_fix1))

  # ---- namespace safe (RFC-1123-ish)
  ns_s1  = replace(replace(local.ns_input_clean, " ", "-"), "_","-")
  ns_s2  = replace(replace(replace(replace(replace(local.ns_s1, ".", "-"), "/", "-"), ":", "-"), "--", "-"), "--", "-")
  ns_f1  = length(local.ns_s2) > 0 && (startswith(local.ns_s2, "-") || startswith(local.ns_s2, ".")) ? "n${local.ns_s2}" : local.ns_s2
  ns_f2  = length(local.ns_f1) > 0 && (endswith(local.ns_f1, "-") || endswith(local.ns_f1, ".")) ? "${local.ns_f1}0" : local.ns_f1
  ns     = length(local.ns_f2) == 0 ? "default" : local.ns_f2

  # --- normalized db type & storage class ---
  db_type_lc_raw = lower(trimspace(var.db_type))
  db_type_lc     = replace(replace(local.db_type_lc_raw, "\"",""), "\\","")

  storage_class_clean_raw = trimspace(var.storage_class)
  storage_class_clean     = replace(replace(local.storage_class_clean_raw, "\"",""), "\\","")

  # --- lookups instead of long ternaries ---
  image_map = {
    postgresql = "postgres:${var.image_tag}"
    mysql      = "mysql:${var.image_tag}"
    mongodb    = "mongo:${var.image_tag}"
  }
  db_image = lookup(local.image_map, local.db_type_lc, "")

  user_env_map = {
    postgresql = "POSTGRES_USER"
    mysql      = "MYSQL_USER"
    mongodb    = "MONGO_INITDB_ROOT_USERNAME"
  }
  db_user_env = lookup(local.user_env_map, local.db_type_lc, "")

  pass_env_map = {
    postgresql = "POSTGRES_PASSWORD"
    mysql      = "MYSQL_PASSWORD"
    mongodb    = "MONGO_INITDB_ROOT_PASSWORD"
  }
  db_password_env = lookup(local.pass_env_map, local.db_type_lc, "")

  name_env_map = {
    postgresql = "POSTGRES_DB"
    mysql      = "MYSQL_DATABASE"
    mongodb    = "MONGO_INITDB_DATABASE"
  }
  db_name_env = lookup(local.name_env_map, local.db_type_lc, "")

  port_map        = { postgresql = 5432, mysql = 3306, mongodb = 27017 }
  db_port_default = lookup(local.port_map, local.db_type_lc, 0)
  db_port         = var.db_port != 0 ? var.db_port : local.db_port_default

  mount_map = {
    postgresql = "/var/lib/postgresql/data"
    mysql      = "/var/lib/mysql"
    mongodb    = "/data/db"
  }
  db_mount_path = lookup(local.mount_map, local.db_type_lc, "/data")

  args_map = {
    postgresql = ["-c","max_connections=${var.db_max_connections}", "-c","superuser_reserved_connections=3"]
    mysql      = ["--max_connections=${var.db_max_connections}"]
    mongodb    = []
  }
  db_args = lookup(local.args_map, local.db_type_lc, [])

  # --- nodeSelector (cleaned) ---
  node_selector_key_raw     = trimspace(var.node_selector_key)
  node_selector_value_raw   = trimspace(var.node_selector_value)
  node_selector_key_clean   = lower(replace(replace(replace(local.node_selector_key_raw,   "\"",""), "\\",""), "'",""))
  node_selector_value_clean =        replace(replace(replace(local.node_selector_value_raw, "\"",""), "\\",""), "'","")

  node_selector_map = (
  length(local.node_selector_key_clean) > 0 && length(local.node_selector_value_clean) > 0
  ? tomap({ (local.node_selector_key_clean) = local.node_selector_value_clean })
  : tomap({})
  )

  # --- cleaned env values (used in postStart as well) ---
  db_username_clean = replace(replace(replace(trimspace(var.db_username), "\"",""), "\\",""), "'","")
  db_password_clean = replace(replace(replace(trimspace(var.db_password), "\"",""), "\\",""), "'","")
  db_name_env_clean = replace(replace(replace(trimspace(var.db_name),    "\"",""), "\\",""), "'","")

  # Build env list (for mysql we also pass root password as var)
  env_vars_list = concat(
    length(local.db_user_env)     > 0 ? [{ name = local.db_user_env,     value = local.db_username_clean }] : [],
    length(local.db_password_env) > 0 ? [{ name = local.db_password_env, value = local.db_password_clean }] : [],
    length(local.db_name_env)     > 0 ? [{ name = local.db_name_env,     value = local.db_name_env_clean }] : [],
    local.db_type_lc == "mysql" ? [{ name = "MYSQL_ROOT_PASSWORD", value = var.db_root_password }] : []
  )

  env_vars = { for e in local.env_vars_list : e.name => e.value }

  # --- Longhorn recurring backup schedule JSON (applied when enabled) ---
  backup_sched_json = jsonencode([
    {
      name   = "tf-${local.name}"
      task   = "backup"
      cron   = var.backup_cron
      retain = var.backup_retain
      labels = {}
    }
  ])
}

############################
# Namespace (skip if "default")
############################
resource "kubernetes_namespace" "ns" {
  count = local.ns == "default" ? 0 : 1
  metadata { name = local.ns }
}

############################
# PersistentVolumeClaim
############################
resource "kubernetes_persistent_volume_claim" "db_pvc" {
  metadata {
    name      = "${local.name}-pvc"
    namespace = local.ns

    # If backups are enabled, attach Longhorn recurring backup schedule via annotation.
    annotations = merge(
      {},
      var.backup_enabled ? {
        "recurring-job.longhorn.io/backup"     = local.backup_sched_json
        "recurring-job.longhorn.io/quickbackup" = "enabled"
      } : {}
    )
  }

  spec {
    access_modes = ["ReadWriteOnce"]

    resources {
      requests = { storage = "${var.storage_size}Gi" }
    }

    storage_class_name = length(local.storage_class_clean) > 0 ? local.storage_class_clean : null
  }

  depends_on = [kubernetes_namespace.ns]
}

############################
# Deployment
############################
resource "kubernetes_deployment" "db" {
  metadata {
    name      = local.name
    namespace = local.ns
    labels    = {
      app  = local.name
      role = "db"  # important for NetworkPolicy targeting
    }
  }

  spec {
    replicas = var.replica_count

    selector { match_labels = { app = local.name } }

    template {
      metadata {
        labels = {
          app  = local.name
          role = "db"
        }
      }

      spec {
        node_selector = local.node_selector_map
        termination_grace_period_seconds = 60

        container {
          name  = local.name
          image = local.db_image

          dynamic "env" {
            for_each = local.env_vars
            iterator = pair
            content {
              name  = pair.key
              value = pair.value
            }
          }

          args = local.db_args

          port { container_port = local.db_port }

          # --- Health probes (MySQL & others) ---
          liveness_probe {
            tcp_socket { port = local.db_port }
            initial_delay_seconds = 30
            period_seconds        = 10
          }

          readiness_probe {
            tcp_socket { port = local.db_port }
            initial_delay_seconds = 10
            period_seconds        = 5
          }

          # --- Lifecycle hooks for MySQL idempotent user/database ensure ---
          lifecycle {
            # graceful stop helps Longhorn snapshots be clean
            pre_stop {
              exec {
                command = [
                  "sh", "-c",
                  # Only for MySQL containers
                  "[ -n \"$MYSQL_ROOT_PASSWORD\" ] && mysqladmin -uroot -p\"$MYSQL_ROOT_PASSWORD\" shutdown || true"
                ]
              }
            }

            post_start {
              exec {
                command = [
                  "sh", "-c",
                  join(" ", [
                    # Run only for MySQL; wait for port, then ensure db/user/grants every boot.
                    "[ -z \"$MYSQL_ROOT_PASSWORD\" ] && exit 0;",
                    "for i in $(seq 1 60); do",
                    "  mysqladmin ping -h 127.0.0.1 -uroot -p\"$MYSQL_ROOT_PASSWORD\" >/dev/null 2>&1 && break;",
                    "  sleep 2;",
                    "done;",
                    "mysql -h 127.0.0.1 -uroot -p\"$MYSQL_ROOT_PASSWORD\"",
                    "-e",
                    "\"CREATE DATABASE IF NOT EXISTS \\`${local.db_name_env_clean}\\`;",
                    "CREATE USER IF NOT EXISTS '${local.db_username_clean}'@'%' IDENTIFIED BY '${local.db_password_clean}';",
                    "ALTER USER '${local.db_username_clean}'@'%' IDENTIFIED BY '${local.db_password_clean}';",
                    "GRANT ALL PRIVILEGES ON \\`${local.db_name_env_clean}\\`.* TO '${local.db_username_clean}'@'%';",
                    "FLUSH PRIVILEGES;\""
                  ])
                ]
              }
            }
          }

          volume_mount {
            name       = "db-storage"
            mount_path = local.db_mount_path
          }
        }

        volume {
          name = "db-storage"
          persistent_volume_claim {
            claim_name = kubernetes_persistent_volume_claim.db_pvc.metadata[0].name
          }
        }
      }
    }
  }

  depends_on = [kubernetes_namespace.ns]
}

############################
# Service
############################
resource "kubernetes_service" "db" {
  metadata {
    name      = local.name
    namespace = local.ns
  }

  spec {
    selector = { app = local.name }

    port {
      protocol    = "TCP"
      port        = local.db_port
      target_port = local.db_port
    }

    type = var.expose_external ? "NodePort" : "ClusterIP"
  }

  depends_on = [kubernetes_namespace.ns]
}

############################
# NetworkPolicy (optional IP allowlist)
############################
resource "kubernetes_network_policy" "db_firewall" {
  count = length(var.firewall_ip) > 0 ? 1 : 0

  metadata {
    name      = "${local.name}-firewall"
    namespace = local.ns
  }

  spec {
    pod_selector { match_labels = { app = local.name } }
    policy_types = ["Ingress"]

    ingress {
      dynamic "from" {
        for_each = var.firewall_ip
        iterator = src
        content {
          ip_block { cidr = src.value }
        }
      }

      ports {
        protocol = "TCP"
        port     = local.db_port
      }
    }
  }

  depends_on = [kubernetes_namespace.ns]
}

#############################################
# NetworkPolicy: allow phpMyAdmin to ALL DBs (any namespace)
#############################################
resource "kubernetes_network_policy" "allow_phpmyadmin_to_all_db" {
  metadata {
    # unique per DB to avoid AlreadyExists when many DBs live in same namespace
    name      = "allow-phpmyadmin-to-all-db-${local.name}"
    namespace = local.ns
  }

  spec {
    # Target: ANY pod labeled role=db (we label your DB pods accordingly)
    pod_selector {
      match_labels = {
        role = "db"
      }
    }

    policy_types = ["Ingress"]

    ingress {
      # Source: pods labeled app=phpmyadmin in ANY namespace
      # (namespace_selector {} matches all namespaces; ANDed with pod_selector)
      from {
        namespace_selector {}
        pod_selector {
          match_labels = {
            app = "phpmyadmin"
          }
        }
      }

      # MySQL
      ports {
        port     = 3306
        protocol = "TCP"
      }

      # PostgreSQL (keep if you support it)
      ports {
        port     = 5432
        protocol = "TCP"
      }

      # MongoDB (keep if you support it)
      ports {
        port     = 27017
        protocol = "TCP"
      }
    }
  }

  depends_on = [kubernetes_namespace.ns]
}

