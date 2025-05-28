variable "db_name" {
  description = "The name of the database instance (also used for resource naming)"
  type        = string
}

variable "db_type" {
  description = "The type of the database: postgresql, mysql, or mongodb"
  type        = string
}

variable "db_username" {
  description = "Username to access the database"
  type        = string
}

variable "db_password" {
  description = "Password to access the database"
  type        = string
}

variable "replica_count" {
  description = "Number of pod replicas for high availability"
  type        = number
}

variable "storage_size" {
  description = "Storage size (in GB) for the Persistent Volume Claim"
  type        = number
}

variable "backup_enabled" {
  description = "Enable or disable backup functionality (not yet implemented)"
  type        = bool
  default     = false
}

variable "storage_class" {
  description = "Kubernetes storage class to use (e.g., local-path, standard)"
  type        = string
  default     = "local-path"
}

variable "expose_external" {
  description = "Whether to expose the service externally via NodePort"
  type        = bool
  default     = true
}

variable "node_port" {
  description = "NodePort to expose the database externally (0 for auto-assignment)"
  type        = number
  default     = 0
}

variable "firewall_ip" {
  description = "Optional firewall IP or CIDR block (for auditing or future NetworkPolicy use)"
  type        = string
  default     = ""
}

variable "namespace" {
  description = "Kubernetes namespace for isolating the resources"
  type        = string
  default     = "default"
}

variable "image_tag" {
  description = "Docker image tag to use (e.g., latest, 13-alpine)"
  type        = string
  default     = "latest"
}
