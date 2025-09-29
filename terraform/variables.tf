############################
# Core DB settings
############################
variable "db_name" {
  description = "The name of the database instance (also used for resource naming)"
  type        = string
  validation {
    condition     = length(trimspace(var.db_name)) > 0
    error_message = "db_name must be non-empty."
  }
}

variable "db_type" {
  description = "Database type: postgresql, mysql, or mongodb"
  type        = string
  validation {
    condition = contains(
      ["postgresql", "mysql", "mongodb"],
      replace(replace(lower(var.db_type), "\"", ""), "\\", "")
    )
    error_message = "db_type must be one of: postgresql, mysql, mongodb."
  }
}

variable "db_username" {
  description = "Username to access the database"
  type        = string
  validation {
    condition     = length(trimspace(var.db_username)) > 0
    error_message = "db_username must be non-empty."
  }
}

variable "db_password" {
  description = "Password to access the database"
  type        = string
  sensitive   = true
  validation {
    condition     = length(trimspace(var.db_password)) > 0
    error_message = "db_password must be non-empty."
  }
}

# Only used for MySQL (for postStart ensure & admin)
variable "db_root_password" {
  description = "MySQL root password (used by postStart hook to ensure users/db each boot)"
  type        = string
  default     = "rootpass"
  sensitive   = true
}

variable "replica_count" {
  description = "Number of pod replicas"
  type        = number
  default     = 1
  validation {
    condition     = var.replica_count >= 1
    error_message = "replica_count must be >= 1."
  }
}

variable "storage_size" {
  description = "Storage size (Gi) for the PVC"
  type        = number
  default     = 1
  validation {
    condition     = var.storage_size >= 1
    error_message = "storage_size must be at least 1 Gi."
  }
}

variable "db_max_connections" {
  description = "Maximum DB connections"
  type        = number
  default     = 50
  validation {
    condition     = var.db_max_connections >= 1
    error_message = "db_max_connections must be >= 1."
  }
}

############################
# Scheduling / placement
############################
variable "namespace" {
  description = "Kubernetes namespace"
  type        = string
  default     = "default"
}

variable "node_selector_key" {
  description = "Node label key to pin the pod (e.g. topology.kubernetes.io/zone)"
  type        = string
  default     = ""
}

variable "node_selector_value" {
  description = "Node label value to pin the pod (e.g. dc1)"
  type        = string
  default     = ""
}

############################
# Storage / Longhorn
############################
variable "storage_class" {
  description = "StorageClass name (e.g., longhorn)"
  type        = string
  default     = "longhorn"
}

variable "backup_enabled" {
  description = "Enable recurring Longhorn backups on the PVC"
  type        = bool
  default     = false
}

variable "backup_cron" {
  description = "Backup cron expression (Longhorn recurring job on the PVC)"
  type        = string
  default     = "0 2 * * 0"
}

variable "backup_retain" {
  description = "Number of backups to retain"
  type        = number
  default     = 7
}

# Kept for service compatibility (restore is handled by your LonghornClient)
variable "restore_from_backup_url" {
  description = "Longhorn backup URL for restore flow (handled in service)"
  type        = string
  default     = ""
  sensitive   = true
}

############################
# Networking
############################
variable "expose_external" {
  description = "Expose the service externally via NodePort"
  type        = bool
  default     = true
}

variable "firewall_ip" {
  description = "List of IPs/CIDR blocks allowed to access the DB (e.g. [\"10.0.0.1/32\"])"
  type        = list(string)
  default     = []
}

variable "db_port" {
  description = "Override DB port; 0 => auto by db_type"
  type        = number
  default     = 0
  validation {
    condition     = var.db_port == 0 || (var.db_port >= 1 && var.db_port <= 65535)
    error_message = "db_port must be 0 or a valid TCP port (1–65535)."
  }
}

variable "external_ip" {
  description = "External node IP used with NodePort (for connection string)"
  type        = string
  default     = "10.9.21.70"
}

############################
# Image
############################
variable "image_tag" {
  description = "Docker image tag to use (e.g., latest, 15-alpine)"
  type        = string
  default     = "latest"
  validation {
    condition     = length(trimspace(var.image_tag)) > 0
    error_message = "image_tag must be non-empty."
  }
}
