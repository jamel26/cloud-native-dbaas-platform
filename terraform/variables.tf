variable "db_name" {
  description = "The name of the database instance"
  type        = string
}

variable "db_type" {
  description = "The type of the database (e.g., postgresql, mysql)"
  type        = string
}

variable "db_username" {
  description = "The username for the database"
  type        = string
}

variable "db_password" {
  description = "The password for the database"
  type        = string
  sensitive   = true
}

variable "storage_size" {
  description = "The storage size for the PVC in GiB"
  type        = number
}

variable "replica_count" {
  description = "Number of replicas for the deployment"
  type        = number
  default     = 1
}

variable "availability_zone" {
  description = "The availability zone for the resources"
  type        = string
  default     = ""
}

variable "backup_enabled" {
  description = "Whether backups are enabled"
  type        = bool
  default     = false
}

variable "storage_class" {
  description = "The storage class for the PVC"
  type        = string
  default     = "standard"
}

variable "expose_external" {
  description = "Whether to expose the service externally via NodePort"
  type        = bool
  default     = true
}

variable "firewall_ip" {
  description = "IP range for firewall rules"
  type        = string
  default     = ""
}

variable "node_port" {
  description = "NodePort for external access (30000-32767)"
  type        = number
  default     = 30081
}