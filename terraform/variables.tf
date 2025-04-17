variable "db_name" {
  description = "Name of the database"
  type        = string
}

variable "db_type" {
  description = "Database type (MYSQL or POSTGRES)"
  type        = string
  validation {
    condition     = contains(["MYSQL", "POSTGRES"], var.db_type)
    error_message = "db_type must be MYSQL or POSTGRES"
  }
}

variable "db_username" {
  description = "Database username"
  type        = string
  default     = "admin"
}

variable "db_password" {
  description = "Database password"
  type        = string
  sensitive   = true
}

variable "storage_size" {
  description = "Storage size in GiB"
  type        = number
  default     = 10
}

variable "replica_count" {
  description = "Number of replicas"
  type        = number
  default     = 1
}

variable "availability_zone" {
  description = "Availability zone for node affinity"
  type        = string
  default     = ""
}

variable "backup_enabled" {
  description = "Enable backups"
  type        = bool
  default     = false
}

variable "firewall_ip" {
  description = "Firewall IP for access control"
  type        = string
  default     = ""
}

variable "storage_class" {
  description = "Storage class for PVC"
  type        = string
  default     = "standard"
}

variable "expose_external" {
  description = "Expose database externally via NodePort"
  type        = bool
  default     = false
}

variable "node_port" {
  description = "NodePort for external access (30000-32767)"
  type        = number
  default     = 30081
}