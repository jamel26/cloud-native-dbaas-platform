variable "external_ip" {
  description = "External IP used for NodePort access (used in connection string)"
  type        = string
  default     = "192.168.204.153"
}

output "external_endpoint" {
  description = "The external IP and NodePort (used by backend for connection string)"
  value       = "${var.external_ip}:${kubernetes_service.db.spec.0.port.0.node_port}"
}

output "database_dns_endpoint" {
  description = "Internal DNS endpoint for the database service"
  value       = "${kubernetes_service.db.metadata[0].name}.${var.namespace}.svc.cluster.local:${kubernetes_service.db.spec[0].port[0].port}"
}

output "deployment_name" {
  description = "The name of the created Kubernetes Deployment"
  value       = kubernetes_deployment.db.metadata[0].name
}

output "pvc_name" {
  description = "The name of the PersistentVolumeClaim"
  value       = kubernetes_persistent_volume_claim.db_pvc.metadata[0].name
}
