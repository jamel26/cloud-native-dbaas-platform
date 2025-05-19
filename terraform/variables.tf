variable "db_name" {
  description = "The name of the database"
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
}

variable "replica_count" {
  description = "The number of replicas for the database"
  type        = number
}

variable "storage_size" {
  description = "The storage size for the database in GB"
  type        = number
}

variable "backup_enabled" {
  description = "Whether backups are enabled for the database"
  type        = bool
  default     = false
}

variable "storage_class" {
  description = "The storage class for the database"
  type        = string
  default     = "local-path"
}

variable "expose_external" {
  description = "Whether the database should be exposed externally"
  type        = bool
  default     = true
}

variable "firewall_ip" {
  description = "The IP address or CIDR block for the firewall"
  type        = string
  default     = ""
}

variable "node_port" {
  description = "The node port for the database service"
  type        = number
  default     = 0
}

variable "namespace" {
  description = "The namespace in which the resources will be created"
  type        = string
  default     = "default" # Set a default namespace
}

variable "image_tag" {
  description = "The tag of the database image to use"
  type        = string
  default     = "latest" # Set a default image tag
}
