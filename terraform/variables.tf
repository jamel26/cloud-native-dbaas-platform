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
  description = "Enable/disable Longhorn recurring backup label on the PVC"
  type        = bool
  default     = false
}

variable "storage_class" {
  description = "Kubernetes storage class to use (e.g., longhorn, standard)"
  type        = string
  default     = "longhorn"
}

variable "expose_external" {
  description = "Whether to expose the service externally via NodePort"
  type        = bool
  default     = true
}

variable "db_max_connections" {
  description = "Maximum number of database connections"
  type        = number
  default     = 50
}

variable "firewall_ip" {
  description = "List of IPs or CIDR blocks allowed to access the DB"
  type        = list(string)
  default     = []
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

# Your backend passes these; keep them declared (safe defaults)
variable "node_selector_key" {
  description = "Label key used to pin the DB pod to specific nodes"
  type        = string
  default     = ""
}

variable "node_selector_value" {
  description = "Label value used to pin the DB pod to specific nodes"
  type        = string
  default     = ""
}

# Used to build external_endpoint output
variable "external_ip" {
  description = "External IP used for NodePort access (used in connection string)"
  type        = string
  default     = "10.9.21.70"
}
